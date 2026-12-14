package com.campus.textai.接口层;

import com.campus.textai.公共.统一响应;
import com.campus.textai.实体.文档;
import com.campus.textai.自然语言处理.检索索引.智能检索索引服务;
import com.campus.textai.数据访问.文档仓库;
import com.campus.textai.业务层.分析历史服务;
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
@RequestMapping("/api/检索")
public class 智能检索接口 {

    private static final Logger log = LoggerFactory.getLogger(智能检索接口.class);

    private final 智能检索索引服务 luceneIndexService;
    private final 文档仓库 documentRepository;
    private final 分析历史服务 historyService;

    public 智能检索接口(智能检索索引服务 luceneIndexService,
                               文档仓库 documentRepository,
                               分析历史服务 historyService) {
        this.luceneIndexService = luceneIndexService;
        this.documentRepository = documentRepository;
        this.historyService = historyService;
    }

    @GetMapping("/搜索")
    public 统一响应<Map<String, Object>> 搜索(@RequestParam String q,
                                                   @RequestParam(defaultValue = "5") int topK) {
        long t0 = System.currentTimeMillis();
        // 上限放到 500：语料一共 500 多条，允许一次把命中全取回来
        int k = Math.max(1, Math.min(topK, 500));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("query", q);
        try {
            var 结果 = luceneIndexService.searchWithTotal(q, k);
            List<Map<String, Object>> hits = 结果.hits();
            data.put("hitCount", hits.size());
            data.put("totalHit", 结果.总数());
            data.put("topK", k);
            data.put("hits", hits);
            historyService.recordRetrieval(q, k, hits.size(), hits, System.currentTimeMillis() - t0);
        } catch (Exception e) {
            log.error("检索失败", e);
            return 统一响应.fail(500, "检索失败：" + e.getMessage());
        }
        return 统一响应.ok(data, System.currentTimeMillis() - t0);
    }

    /**
     * 全量重建索引：以数据库为准重灌 Lucene。
     * 删除过文档、索引与库条数对不上、或索引损坏时用它修复。
     */
    @PostMapping("/重建")
    public 统一响应<Map<String, Object>> 重建索引() {
        long t0 = System.currentTimeMillis();
        try {
            List<文档> docs = documentRepository.findAll();
            luceneIndexService.deleteAll();
            int n = 0;
            for (文档 d : docs) {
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
            return 统一响应.ok(data);
        } catch (Exception e) {
            log.error("索引重建失败", e);
            return 统一响应.fail(500, "索引重建失败：" + e.getMessage());
        }
    }

    /**
     * 健康检查：数据库、Lucene、Python 推理服务、本地大模型
     */
    @GetMapping("/健康")
    public 统一响应<Map<String, Object>> 健康检查() {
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

        return 统一响应.ok(data);
    }
}
