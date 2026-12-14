package com.campus.textai.接口层;

import com.campus.textai.公共.统一响应;
import com.campus.textai.数据传输.导入请求体;
import com.campus.textai.实体.文档;
import com.campus.textai.自然语言处理.检索索引.智能检索索引服务;
import com.campus.textai.数据访问.文档仓库;
import com.campus.textai.业务层.分词工作台服务;
import com.campus.textai.业务层.语料库建议服务;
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
@RequestMapping("/api/语料")
public class 语料库管理接口 {

    private final 文档仓库 documentRepository;
    private final 分词工作台服务 segmentService;
    private final 智能检索索引服务 luceneIndexService;
    private final 语料库建议服务 suggestService;

    public 语料库管理接口(文档仓库 documentRepository,
                            分词工作台服务 segmentService,
                            智能检索索引服务 luceneIndexService,
                            语料库建议服务 suggestService) {
        this.documentRepository = documentRepository;
        this.segmentService = segmentService;
        this.luceneIndexService = luceneIndexService;
        this.suggestService = suggestService;
    }

    /**
     * 导入一条文本：入库 + 分词 + 建索引（最小闭环）
     */
    @PostMapping("/导入")
    public 统一响应<文档> 导入语料(@Valid @RequestBody 导入请求体 req) throws Exception {
        long t0 = System.currentTimeMillis();

        // 去重：标题与正文完全一致的文本不再重复入库，避免语料库出现重复文档
        if (documentRepository.existsByTitleAndContentAndDeletedFalse(req.getTitle(), req.getContent())) {
            return 统一响应.fail(409, "该文本已在语料库中，未重复导入");
        }

        文档 doc = new 文档();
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

        return 统一响应.ok(doc, System.currentTimeMillis() - t0);
    }

    /**
     * 分页查看语料
     */
    @GetMapping("/列表")
    public 统一响应<Map<String, Object>> 语料列表(@RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "10") int size) {
        Page<文档> p = documentRepository.findByDeletedFalse(
                PageRequest.of(Math.max(0, page), size <= 0 ? 10 : Math.min(size, 100),
                        Sort.by(Sort.Direction.DESC, "id")));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", p.getTotalElements());
        data.put("page", p.getNumber());
        data.put("size", p.getSize());
        data.put("items", p.getContent());
        return 统一响应.ok(data);
    }

    /**
     * 查看单篇文章完整内容：列表只显示正文开头，详情给全文与分词结果
     */
    @GetMapping("/详情")
    public 统一响应<文档> 语料详情(@RequestParam long id) {
        var doc = documentRepository.findById(id).orElse(null);
        if (doc == null || Boolean.TRUE.equals(doc.getDeleted())) {
            return 统一响应.fail(404, "文章不存在或已删除");
        }
        return 统一响应.ok(doc);
    }

    /**
     * 修改语料：标题 / 正文 / 分类 / 来源
     * <p>改完重新分词并刷新这一条的索引，保证检索结果和正文一致
     */
    @PostMapping("/更新")
    public 统一响应<文档> 更新语料(@RequestBody Map<String, Object> body) throws Exception {
        long t0 = System.currentTimeMillis();
        Long 编号 = 取编号(body);
        if (编号 == null) {
            return 统一响应.fail(400, "缺少或非法的语料编号");
        }
        long id = 编号;
        var doc = documentRepository.findById(id).orElse(null);
        if (doc == null || Boolean.TRUE.equals(doc.getDeleted())) {
            return 统一响应.fail(404, "文章不存在或已删除");
        }
        String title = 取文本(body, "title");
        String content = 取文本(body, "content");
        if (title.isBlank()) {
            return 统一响应.fail(400, "标题不能为空");
        }
        if (content.isBlank()) {
            return 统一响应.fail(400, "正文不能为空");
        }
        doc.setTitle(title);
        doc.setContent(content);
        String category = 取文本(body, "category");
        String source = 取文本(body, "source");
        if (!category.isBlank()) {
            doc.setCategory(category);
        }
        if (!source.isBlank()) {
            doc.setSource(source);
        }
        doc.setSegContent(segmentService.segToString(title + " " + content));
        doc.setUpdatedAt(LocalDateTime.now());
        documentRepository.save(doc);

        luceneIndexService.upsert(doc.getId(), doc.getTitle(), doc.getContent(),
                doc.getSegContent(), doc.getCategory(), doc.getSource());

        return 统一响应.ok(doc, System.currentTimeMillis() - t0);
    }

    /**
     * 删除语料：数据库做逻辑删除，索引同步移除
     * <p>逻辑删除是为了保留分析记录里的引用，检索里则彻底搜不到
     */
    @PostMapping("/删除")
    public 统一响应<Map<String, Object>> 删除语料(@RequestBody Map<String, Object> body) throws Exception {
        long t0 = System.currentTimeMillis();
        Long 编号 = 取编号(body);
        if (编号 == null) {
            return 统一响应.fail(400, "缺少或非法的语料编号");
        }
        var doc = documentRepository.findById(编号).orElse(null);
        if (doc == null || Boolean.TRUE.equals(doc.getDeleted())) {
            return 统一响应.fail(404, "文章不存在或已删除");
        }
        doc.setDeleted(true);
        doc.setUpdatedAt(LocalDateTime.now());
        documentRepository.save(doc);
        luceneIndexService.删除(doc.getId());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", doc.getId());
        data.put("deleted", true);
        data.put("costMs", System.currentTimeMillis() - t0);
        return 统一响应.ok(data);
    }

    /**
     * 导入前智能预填：根据正文推测主题分类、来源类型与标题
     * <p>三项都只是建议值，前端会填进表单，用户可以下拉选择或直接改写
     */    @PostMapping("/智能建议")
    public 统一响应<Map<String, Object>> 智能建议(@RequestBody Map<String, String> body) {
        String text = body == null ? null : body.get("content");
        if (text == null || text.isBlank()) {
            return 统一响应.fail(400, "正文不能为空");
        }
        if (text.trim().length() < 10) {
            return 统一响应.fail(400, "正文太短，至少 10 个字才能识别");
        }
        return 统一响应.ok(suggestService.suggest(text));
    }

    /**
     * 对任意文本做双引擎分词（前端分词工作台用）
     * GET 版本保留给 Swagger / 脚本调用，长文本请走 POST，避免 URL 超长被 Tomcat 拒绝
     */
    @GetMapping("/分词")
    public 统一响应<Map<String, Object>> 分词查询(@RequestParam String text) {
        return doSegment(text);
    }

    /**
     * 分词 POST 版本：文本放在请求体里，长文本不受 URL 长度限制
     */
    @PostMapping("/分词")
    public 统一响应<Map<String, Object>> 分词处理(@RequestBody Map<String, String> body) {
        return doSegment(body == null ? null : body.get("text"));
    }

    private 统一响应<Map<String, Object>> doSegment(String text) {
        if (text == null || text.isBlank()) {
            return 统一响应.fail(400, "文本不能为空");
        }
        return 统一响应.ok(segmentService.compare(text));
    }

    /** 从请求体里取 id，兼容数字与字符串两种写法；取不到返回 null */
    private Long 取编号(Map<String, Object> body) {
        if (body == null) {
            return null;
        }
        Object v = body.get("id");
        if (v == null) {
            return null;
        }
        try {
            long n = Long.parseLong(String.valueOf(v).trim());
            return n > 0 ? n : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 从请求体里取字符串字段，null 视为空串 */
    private String 取文本(Map<String, Object> body, String key) {
        if (body == null) {
            return "";
        }
        Object v = body.get(key);
        return v == null ? "" : String.valueOf(v).trim();
    }
}
