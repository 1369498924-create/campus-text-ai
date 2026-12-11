package com.campus.textai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 分析历史记录服务：把每次功能调用的输入输出落库
 * <p>
 * 落库失败只记 warn 日志，绝不阻断主流程——分析结果永远优先返回给用户。
 * 记录表既支撑"分析历史"页面，也是报告中数据管理章节的实证。
 */
@Service
public class HistoryService {

    private static final Logger log = LoggerFactory.getLogger(HistoryService.class);

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper mapper = new ObjectMapper();

    public HistoryService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private String json(Object o) {
        try {
            return mapper.writeValueAsString(o);
        } catch (Exception e) {
            return "[]";
        }
    }

    /** 关键词提取记录 */
    public void recordKeyword(Map<String, Object> result, int topN) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO keyword_record(algorithm, keywords_json, top_n, cost_ms) VALUES(?,?,?,?)",
                    "TFIDF+TEXTRANK", json(result.get("merged")), topN,
                    ((Number) result.getOrDefault("costMs", 0)).intValue());
        } catch (Exception e) {
            log.warn("keyword_record 落库失败：{}", e.getMessage());
        }
    }

    /** 命名实体识别记录 */
    public void recordNer(Map<String, Object> result) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO ner_record(algorithm, entity_json, entity_count, cost_ms) VALUES(?,?,?,?)",
                    "HANLP+RULE", json(result.get("entities")),
                    ((Number) result.getOrDefault("total", 0)).intValue(),
                    ((Number) result.getOrDefault("costMs", 0)).intValue());
        } catch (Exception e) {
            log.warn("ner_record 落库失败：{}", e.getMessage());
        }
    }

    /** 文本分类记录 */
    public void recordClassify(Map<String, Object> result) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO classify_record(model, label, score, probs_json, cost_ms) VALUES(?,?,?,?,?)",
                    "MULTINOMIAL-NB", String.valueOf(result.get("label")),
                    new java.math.BigDecimal(String.valueOf(result.getOrDefault("confidence", 0))),
                    json(result.get("top")),
                    ((Number) result.getOrDefault("costMs", 0)).intValue());
        } catch (Exception e) {
            log.warn("classify_record 落库失败：{}", e.getMessage());
        }
    }

    /** 情感分析记录 */
    public void recordSentiment(Map<String, Object> result) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO sentiment_record(model, polarity, score, emotion_json, cost_ms) VALUES(?,?,?,?,?)",
                    "DICT-RULE", String.valueOf(result.get("polarity")),
                    new java.math.BigDecimal(String.valueOf(result.getOrDefault("score", 0))),
                    json(result.get("hits")),
                    ((Number) result.getOrDefault("costMs", 0)).intValue());
        } catch (Exception e) {
            log.warn("sentiment_record 落库失败：{}", e.getMessage());
        }
    }

    /** 检索日志 */
    public void recordRetrieval(String query, int topK, int hitCount, Object recallInfo, long costMs) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO retrieval_log(query, mode, top_k, hit_count, recall_json, cost_ms) VALUES(?,?,?,?,?,?)",
                    query, "BM25", topK, hitCount, json(recallInfo), (int) costMs);
        } catch (Exception e) {
            log.warn("retrieval_log 落库失败：{}", e.getMessage());
        }
    }

    /** 摘要记录 */
    public void recordSummary(String mode, String summaryText, int costMs, String metricsJson) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO summary_record(mode, summary_text, rouge_json, cost_ms) VALUES(?,?,?,?)",
                    mode, summaryText, metricsJson == null ? "{}" : metricsJson, costMs);
        } catch (Exception e) {
            log.warn("summary_record 落库失败：{}", e.getMessage());
        }
    }

    /** 问答：先建会话再写两条消息 */
    public void recordQa(String question, String answer, Object citations, int costMs) {
        try {
            jdbcTemplate.update("INSERT INTO qa_session(title) VALUES(?)",
                    question.length() > 60 ? question.substring(0, 60) : question);
            Long sessionId = jdbcTemplate.queryForObject(
                    "SELECT MAX(id) FROM qa_session", Long.class);
            jdbcTemplate.update(
                    "INSERT INTO qa_message(session_id, role, content, citations_json, model, cost_ms) VALUES(?,?,?,?,?,?)",
                    sessionId, "user", question, "[]", "qwen2.5-7b-instruct", 0);
            jdbcTemplate.update(
                    "INSERT INTO qa_message(session_id, role, content, citations_json, model, cost_ms) VALUES(?,?,?,?,?,?)",
                    sessionId, "assistant", answer, json(citations), "qwen2.5-7b-instruct", costMs);
        } catch (Exception e) {
            log.warn("qa_message 落库失败：{}", e.getMessage());
        }
    }

    /** 智能体报告记录 */
    public void recordReport(String title, String content, String toolsJson) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO agent_report(title, intent, tools_json, content) VALUES(?,?,?,?)",
                    title, "CAMPUS_TEXT_ANALYSIS", toolsJson == null ? "[]" : toolsJson, content);
        } catch (Exception e) {
            log.warn("agent_report 落库失败：{}", e.getMessage());
        }
    }

    /** 聚类批次记录 */
    public void recordCluster(int k, int docCount, long costMs) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO cluster_run(name, algorithm, k, doc_count, cost_ms) VALUES(?,?,?,?,?)",
                    "聚类批次", "KMEANS", k, docCount, (int) costMs);
            jdbcTemplate.update("UPDATE cluster_run SET quality_score=0 WHERE quality_score IS NULL");
        } catch (Exception e) {
            log.warn("cluster_run 落库失败：{}", e.getMessage());
        }
    }

    /** 各记录表的条数统计 */
    public Map<String, Object> stats() {
        Map<String, Object> m = new LinkedHashMap<>();
        String[][] tables = {
                {"keyword_record", "关键词记录"}, {"ner_record", "实体记录"},
                {"classify_record", "分类记录"}, {"sentiment_record", "情感记录"},
                {"retrieval_log", "检索日志"}, {"summary_record", "摘要记录"},
                {"qa_message", "问答消息"}, {"agent_report", "分析报告"},
                {"cluster_run", "聚类批次"}
        };
        for (String[] t : tables) {
            try {
                Integer n = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + t[0], Integer.class);
                m.put(t[1], n == null ? 0 : n);
            } catch (Exception e) {
                m.put(t[1], 0);
            }
        }
        return m;
    }

    /** 通用最近记录查询：表名走白名单，避免 SQL 注入 */
    public List<Map<String, Object>> recent(String type, int limit) {
        String table;
        String[] fields;
        switch (type) {
            case "keyword" -> {
                table = "keyword_record";
                fields = new String[]{"id", "algorithm", "top_n", "cost_ms", "created_at"};
            }
            case "ner" -> {
                table = "ner_record";
                fields = new String[]{"id", "algorithm", "entity_count", "cost_ms", "created_at"};
            }
            case "classify" -> {
                table = "classify_record";
                fields = new String[]{"id", "model", "label", "score", "created_at"};
            }
            case "sentiment" -> {
                table = "sentiment_record";
                fields = new String[]{"id", "polarity", "score", "cost_ms", "created_at"};
            }
            case "retrieval" -> {
                table = "retrieval_log";
                fields = new String[]{"id", "query", "mode", "hit_count", "cost_ms", "created_at"};
            }
            case "summary" -> {
                table = "summary_record";
                fields = new String[]{"id", "mode", "cost_ms", "created_at"};
            }
            case "qa" -> {
                table = "qa_session";
                fields = new String[]{"id", "title", "created_at"};
            }
            case "report" -> {
                table = "agent_report";
                fields = new String[]{"id", "title", "intent", "created_at"};
            }
            default -> {
                return new ArrayList<>();
            }
        }
        try {
            String sql = "SELECT " + String.join(",", fields) + " FROM " + table
                    + " ORDER BY id DESC LIMIT ?";
            return jdbcTemplate.query(sql, (rs, i) -> {
                Map<String, Object> row = new LinkedHashMap<>();
                for (String f : fields) {
                    row.put(f, rs.getObject(f));
                }
                return row;
            }, limit);
        } catch (Exception e) {
            log.warn("查询历史失败 {}：{}", table, e.getMessage());
            return new ArrayList<>();
        }
    }

    /** 一键聚合：页面初始化用 */
    public Map<String, Object> overview() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("counts", stats());
        m.put("recent", Map.of(
                "keyword", recent("keyword", 5),
                "ner", recent("ner", 5),
                "classify", recent("classify", 5),
                "sentiment", recent("sentiment", 5),
                "retrieval", recent("retrieval", 5),
                "qa", recent("qa", 5),
                "report", recent("report", 5)
        ));
        return m;
    }
}
