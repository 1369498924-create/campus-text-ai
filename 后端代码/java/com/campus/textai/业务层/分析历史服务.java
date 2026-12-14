package com.campus.textai.业务层;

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
public class 分析历史服务 {

    private static final Logger log = LoggerFactory.getLogger(分析历史服务.class);

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper mapper = new ObjectMapper();

    public 分析历史服务(JdbcTemplate jdbcTemplate) {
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
                    "INSERT INTO `关键词记录`(`算法`, `关键词明细`, `取词数`, `耗时毫秒`) VALUES(?,?,?,?)",
                    "TFIDF+TEXTRANK", json(result.get("merged")), topN,
                    ((Number) result.getOrDefault("costMs", 0)).intValue());
        } catch (Exception e) {
            log.warn("关键词记录 落库失败：{}", e.getMessage());
        }
    }

    /** 命名实体识别记录 */
    public void recordNer(Map<String, Object> result) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO `实体识别记录`(`算法`, `实体明细`, `实体数量`, `耗时毫秒`) VALUES(?,?,?,?)",
                    "HANLP+RULE", json(result.get("entities")),
                    ((Number) result.getOrDefault("total", 0)).intValue(),
                    ((Number) result.getOrDefault("costMs", 0)).intValue());
        } catch (Exception e) {
            log.warn("实体识别记录 落库失败：{}", e.getMessage());
        }
    }

    /** 文本分类记录 */
    public void recordClassify(Map<String, Object> result) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO `分类记录`(`模型`, `标签`, `得分`, `概率明细`, `耗时毫秒`) VALUES(?,?,?,?,?)",
                    "MULTINOMIAL-NB", String.valueOf(result.get("label")),
                    new java.math.BigDecimal(String.valueOf(result.getOrDefault("confidence", 0))),
                    json(result.get("top")),
                    ((Number) result.getOrDefault("costMs", 0)).intValue());
        } catch (Exception e) {
            log.warn("分类记录 落库失败：{}", e.getMessage());
        }
    }

    /** 情感分析记录 */
    public void recordSentiment(Map<String, Object> result) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO `情感分析记录`(`模型`, `极性`, `得分`, `情感明细`, `耗时毫秒`) VALUES(?,?,?,?,?)",
                    "DICT-RULE", String.valueOf(result.get("polarity")),
                    new java.math.BigDecimal(String.valueOf(result.getOrDefault("score", 0))),
                    json(result.get("hits")),
                    ((Number) result.getOrDefault("costMs", 0)).intValue());
        } catch (Exception e) {
            log.warn("情感分析记录 落库失败：{}", e.getMessage());
        }
    }

    /** 检索日志 */
    public void recordRetrieval(String query, int topK, int hitCount, Object recallInfo, long costMs) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO `检索日志`(`检索词`, `模式`, `取回数`, `命中数`, `召回明细`, `耗时毫秒`) VALUES(?,?,?,?,?,?)",
                    query, "BM25", topK, hitCount, json(recallInfo), (int) costMs);
        } catch (Exception e) {
            log.warn("检索日志 落库失败：{}", e.getMessage());
        }
    }

    /** 摘要记录 */
    public void recordSummary(String mode, String summaryText, int costMs, String metricsJson) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO `摘要记录`(`模式`, `摘要正文`, `评估指标`, `耗时毫秒`) VALUES(?,?,?,?)",
                    mode, summaryText, metricsJson == null ? "{}" : metricsJson, costMs);
        } catch (Exception e) {
            log.warn("摘要记录 落库失败：{}", e.getMessage());
        }
    }

    /** 问答：先建会话再写两条消息 */
    public void recordQa(String question, String answer, Object citations, int costMs) {
        try {
            jdbcTemplate.update("INSERT INTO `问答会话`(`标题`) VALUES(?)",
                    question.length() > 60 ? question.substring(0, 60) : question);
            Long sessionId = jdbcTemplate.queryForObject(
                    "SELECT MAX(`编号`) FROM `问答会话`", Long.class);
            jdbcTemplate.update(
                    "INSERT INTO `问答消息`(`会话编号`, `角色`, `内容`, `引用来源`, `模型`, `耗时毫秒`) VALUES(?,?,?,?,?,?)",
                    sessionId, "user", question, "[]", "qwen2.5-7b-instruct", 0);
            jdbcTemplate.update(
                    "INSERT INTO `问答消息`(`会话编号`, `角色`, `内容`, `引用来源`, `模型`, `耗时毫秒`) VALUES(?,?,?,?,?,?)",
                    sessionId, "assistant", answer, json(citations), "qwen2.5-7b-instruct", costMs);
        } catch (Exception e) {
            log.warn("问答消息 落库失败：{}", e.getMessage());
        }
    }

    /** 智能体报告记录 */
    public void recordReport(String title, String content, String toolsJson) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO `生成报告`(`标题`, `意图`, `工具链`, `内容`) VALUES(?,?,?,?)",
                    title, "CAMPUS_TEXT_ANALYSIS", toolsJson == null ? "[]" : toolsJson, content);
        } catch (Exception e) {
            log.warn("生成报告 落库失败：{}", e.getMessage());
        }
    }

    /** 聚类批次记录 */
    public void recordCluster(int k, int docCount, long costMs) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO `聚类批次`(`名称`, `算法`, `簇数`, `文档数`, `耗时毫秒`) VALUES(?,?,?,?,?)",
                    "聚类批次", "KMEANS", k, docCount, (int) costMs);
            jdbcTemplate.update("UPDATE `聚类批次` SET `质量分`=0 WHERE `质量分` IS NULL");
        } catch (Exception e) {
            log.warn("聚类批次 落库失败：{}", e.getMessage());
        }
    }

    /** 各记录表的条数统计 */
    public Map<String, Object> stats() {
        Map<String, Object> m = new LinkedHashMap<>();
        String[][] tables = {
                {"关键词记录", "关键词记录"}, {"实体识别记录", "实体记录"},
                {"分类记录", "分类记录"}, {"情感分析记录", "情感记录"},
                {"检索日志", "检索日志"}, {"摘要记录", "摘要记录"},
                {"问答消息", "问答消息"}, {"生成报告", "分析报告"},
                {"聚类批次", "聚类批次"}
        };
        for (String[] t : tables) {
            try {
                Integer n = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM `" + t[0] + "`", Integer.class);
                m.put(t[1], n == null ? 0 : n);
            } catch (Exception e) {
                m.put(t[1], 0);
            }
        }
        return m;
    }

    /**
     * 通用最近记录查询：表名走白名单，避免 SQL 注入
     * <p>库里字段已经改成中文，这里用「中文列名 AS 英文别名」把结果映射回前端认的键，
     * 这样数据库是全中文的，页面代码不用跟着改。
     */
    public List<Map<String, Object>> recent(String type, int limit) {
        String table;
        // 每项 {中文列名, 返回给前端的键}
        String[][] cols;
        switch (type) {
            case "keyword" -> {
                table = "关键词记录";
                cols = new String[][]{{"编号", "id"}, {"算法", "algorithm"}, {"取词数", "top_n"},
                        {"耗时毫秒", "cost_ms"}, {"创建时间", "created_at"}};
            }
            case "ner" -> {
                table = "实体识别记录";
                cols = new String[][]{{"编号", "id"}, {"算法", "algorithm"}, {"实体数量", "entity_count"},
                        {"耗时毫秒", "cost_ms"}, {"创建时间", "created_at"}};
            }
            case "classify" -> {
                table = "分类记录";
                cols = new String[][]{{"编号", "id"}, {"模型", "model"}, {"标签", "label"},
                        {"得分", "score"}, {"创建时间", "created_at"}};
            }
            case "sentiment" -> {
                table = "情感分析记录";
                cols = new String[][]{{"编号", "id"}, {"极性", "polarity"}, {"得分", "score"},
                        {"耗时毫秒", "cost_ms"}, {"创建时间", "created_at"}};
            }
            case "retrieval" -> {
                table = "检索日志";
                cols = new String[][]{{"编号", "id"}, {"检索词", "query"}, {"模式", "mode"},
                        {"命中数", "hit_count"}, {"耗时毫秒", "cost_ms"}, {"创建时间", "created_at"}};
            }
            case "summary" -> {
                table = "摘要记录";
                cols = new String[][]{{"编号", "id"}, {"模式", "mode"}, {"耗时毫秒", "cost_ms"},
                        {"创建时间", "created_at"}};
            }
            case "qa" -> {
                table = "问答会话";
                cols = new String[][]{{"编号", "id"}, {"标题", "title"}, {"创建时间", "created_at"}};
            }
            case "report" -> {
                table = "生成报告";
                cols = new String[][]{{"编号", "id"}, {"标题", "title"}, {"意图", "intent"},
                        {"创建时间", "created_at"}};
            }
            default -> {
                return new ArrayList<>();
            }
        }
        try {
            List<String> selects = new ArrayList<>();
            for (String[] c : cols) {
                selects.add("`" + c[0] + "` AS " + c[1]);
            }
            String sql = "SELECT " + String.join(",", selects) + " FROM `" + table + "`"
                    + " ORDER BY `编号` DESC LIMIT ?";
            return jdbcTemplate.query(sql, (rs, i) -> {
                Map<String, Object> row = new LinkedHashMap<>();
                for (String[] c : cols) {
                    row.put(c[1], rs.getObject(c[1]));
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
