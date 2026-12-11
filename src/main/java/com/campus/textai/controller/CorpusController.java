package com.campus.textai.controller;

import com.campus.textai.common.ApiResponse;
import com.campus.textai.dto.ImportRequest;
import com.campus.textai.entity.Document;
import com.campus.textai.nlp.index.LuceneIndexService;
import com.campus.textai.repository.DocumentRepository;
import com.campus.textai.service.SegmentService;
import com.campus.textai.service.SuggestService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 语料库管理：导入文本、分页查看、分词结果
 */
@RestController
@RequestMapping("/api/corpus")
public class CorpusController {

    private final DocumentRepository documentRepository;
    private final SegmentService segmentService;
    private final LuceneIndexService luceneIndexService;
    private final SuggestService suggestService;

    public CorpusController(DocumentRepository documentRepository,
                            SegmentService segmentService,
                            LuceneIndexService luceneIndexService,
                            SuggestService suggestService) {
        this.documentRepository = documentRepository;
        this.segmentService = segmentService;
        this.luceneIndexService = luceneIndexService;
        this.suggestService = suggestService;
    }

    /**
     * 导入一条文本：入库 + 分词 + 建索引（最小闭环）
     */
    @PostMapping("/import")
    public ApiResponse<Document> importDoc(@Valid @RequestBody ImportRequest req) throws Exception {
        long t0 = System.currentTimeMillis();

        // 去重：标题与正文完全一致的文本不再重复入库，避免语料库出现重复文档
        if (documentRepository.existsByTitleAndContentAndDeletedFalse(req.getTitle(), req.getContent())) {
            return ApiResponse.fail(409, "该文本已在语料库中，未重复导入");
        }

        Document doc = new Document();
        doc.setTitle(req.getTitle());
        doc.setContent(req.getContent());
        doc.setCategory(req.getCategory() == null ? "未分类" : req.getCategory());
        doc.setSource(req.getSource() == null ? "手动录入" : req.getSource());
        doc.setCreatedAt(LocalDateTime.now());
        doc.setUpdatedAt(LocalDateTime.now());
        doc.setSegContent(segmentService.segToString(req.getTitle() + " " + req.getContent()));
        documentRepository.save(doc);

        luceneIndexService.upsert(doc.getId(), doc.getTitle(), doc.getContent(),
                doc.getSegContent(), doc.getCategory(), doc.getSource());

        return ApiResponse.ok(doc, System.currentTimeMillis() - t0);
    }

    /**
     * 分页查看语料
     */
    @GetMapping("/list")
    public ApiResponse<Map<String, Object>> list(@RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "10") int size) {
        Page<Document> p = documentRepository.findByDeletedFalse(
                PageRequest.of(Math.max(0, page), size <= 0 ? 10 : Math.min(size, 100),
                        Sort.by(Sort.Direction.DESC, "id")));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", p.getTotalElements());
        data.put("page", p.getNumber());
        data.put("size", p.getSize());
        data.put("items", p.getContent());
        return ApiResponse.ok(data);
    }

    /**
     * 查看单篇文章完整内容：列表只显示正文开头，详情给全文与分词结果
     */
    @GetMapping("/detail")
    public ApiResponse<Document> detail(@RequestParam long id) {
        var doc = documentRepository.findById(id).orElse(null);
        if (doc == null || Boolean.TRUE.equals(doc.getDeleted())) {
            return ApiResponse.fail(404, "文章不存在或已删除");
        }
        return ApiResponse.ok(doc);
    }

    /**
     * 导入前智能预填：根据正文推测主题分类、来源类型与标题
     * <p>三项都只是建议值，前端会填进表单，用户可以下拉选择或直接改写
     */
    @PostMapping("/suggest")
    public ApiResponse<Map<String, Object>> suggest(@RequestBody Map<String, String> body) {
        String text = body == null ? null : body.get("content");
        if (text == null || text.isBlank()) {
            return ApiResponse.fail(400, "正文不能为空");
        }
        if (text.trim().length() < 10) {
            return ApiResponse.fail(400, "正文太短，至少 10 个字才能识别");
        }
        return ApiResponse.ok(suggestService.suggest(text));
    }

    /**
     * 对任意文本做双引擎分词（前端分词工作台用）
     * GET 版本保留给 Swagger / 脚本调用，长文本请走 POST，避免 URL 超长被 Tomcat 拒绝
     */
    @GetMapping("/segment")
    public ApiResponse<Map<String, Object>> segment(@RequestParam String text) {
        return doSegment(text);
    }

    /**
     * 分词 POST 版本：文本放在请求体里，长文本不受 URL 长度限制
     */
    @PostMapping("/segment")
    public ApiResponse<Map<String, Object>> segmentByBody(@RequestBody Map<String, String> body) {
        return doSegment(body == null ? null : body.get("text"));
    }

    private ApiResponse<Map<String, Object>> doSegment(String text) {
        if (text == null || text.isBlank()) {
            return ApiResponse.fail(400, "文本不能为空");
        }
        return ApiResponse.ok(segmentService.compare(text));
    }
}
