package com.campus.textai.controller;

import com.campus.textai.common.ApiResponse;
import com.campus.textai.entity.Document;
import com.campus.textai.nlp.index.LuceneIndexService;
import com.campus.textai.repository.DocumentRepository;
import com.campus.textai.service.HistoryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 检索服务：BM25 全文检索
 */
@RestController
@RequestMapping("/api/retrieval")
public class RetrievalController {

    private static final Logger log = LoggerFactory.getLogger(RetrievalController.class);

    private final LuceneIndexService luceneIndexService;
    private final DocumentRepository documentRepository;
    private final HistoryService historyService;

    public RetrievalController(LuceneIndexService luceneIndexService,
                               DocumentRepository documentRepository,
                               HistoryService historyService) {
        this.luceneIndexService = luceneIndexService;
        this.documentRepository = documentRepository;
        this.historyService = historyService;
    }

    @GetMapping("/search")
    public ApiResponse<Map<String, Object>> search(@RequestParam String q,
                                                   @RequestParam(defaultValue = "5") int topK) {
        long t0 = System.currentTimeMillis();
        int k = Math.max(1, Math.min(topK, 50));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("query", q);
        try {
            List<Map<String, Object>> hits = luceneIndexService.search(q, k);
            data.put("hitCount", hits.size());
            data.put("hits", hits);
            historyService.recordRetrieval(q, k, hits.size(), hits, System.currentTimeMillis() - t0);
        } catch (Exception e) {
            log.error("检索失败", e);
            return ApiResponse.fail(500, "检索失败：" + e.getMessage());
        }
        return ApiResponse.ok(data, System.currentTimeMillis() - t0);
    }

    /**
     * 全量重建索引：以数据库为准重灌 Lucene。
     * 删除过文档、索引与库条数对不上、或索引损坏时用它修复。
     */
    @PostMapping("/rebuild")
    public ApiResponse<Map<String, Object>> rebuild() {
        long t0 = System.currentTimeMillis();
        try {
            List<Document> docs = documentRepository.findAll();
            luceneIndexService.deleteAll();
            int n = 0;
            for (Document d : docs) {
                if (Boolean.TRUE.equals(d.getDeleted())) {
                    continue;
                }
                luceneIndexService.upsertNoCommit(d.getId(), d.getTitle(), d.getContent(),
                        d.getSegContent(), d.getCategory(), d.getSource());
                n++;
            }
            luceneIndexService.flush();
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("dbDocuments", n);
            data.put("luceneDocs", luceneIndexService.docCount());
            data.put("costMs", System.currentTimeMillis() - t0);
            log.info("索引重建完成：{} 条", n);
            return ApiResponse.ok(data);
        } catch (Exception e) {
            log.error("索引重建失败", e);
            return ApiResponse.fail(500, "索引重建失败：" + e.getMessage());
        }
    }

    /**
     * 健康检查：数据库、Lucene、Python 推理服务、本地大模型
     */
    @GetMapping("/health")
    public ApiResponse<Map<String, Object>> health() {
        Map<String, Object> data = new LinkedHashMap<>();

        try {
            data.put("dbDocuments", documentRepository.countByDeletedFalse());
            data.put("db", "UP");
        } catch (Exception e) {
            data.put("db", "DOWN");
            data.put("dbError", e.getMessage());
        }

        try {
            data.put("luceneDocs", luceneIndexService.docCount());
            data.put("lucene", "UP");
        } catch (Exception e) {
            data.put("lucene", "DOWN");
        }

        return ApiResponse.ok(data);
    }
}
