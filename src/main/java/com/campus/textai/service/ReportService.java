package com.campus.textai.service;

import com.campus.textai.entity.Document;
import com.campus.textai.nlp.llm.LlmClient;
import com.campus.textai.repository.DocumentRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 智能体报告生成服务
 * <p>
 * 模拟"智能体"工作流：先规划统计维度，再采集数据，最后交给本地大模型撰写分析结论。
 * 统计部分是确定性代码，生成部分由模型完成，两者拼接成完整报告，避免模型编造数字。
 */
@Service
public class ReportService {

    private static final String SYSTEM_PROMPT =
            "你是校园数据分析师。请基于用户给出的统计数据，写一份结构清晰的校园文本分析简报。"
                    + "要求：分三段（总体情况、主要发现、建议），每段 2-3 句，总字数不超过 400 字；"
                    + "只能引用给出的数字，不得自行编造；使用简洁的书面中文。";

    /** 抽样做情感分析的文档数，控制响应时间 */
    private static final int SENTIMENT_SAMPLE = 40;

    private final DocumentRepository documentRepository;
    private final SentimentService sentimentService;
    private final LlmClient llmClient;
    private final HistoryService historyService;

    public ReportService(DocumentRepository documentRepository,
                         SentimentService sentimentService,
                         LlmClient llmClient,
                         HistoryService historyService) {
        this.documentRepository = documentRepository;
        this.sentimentService = sentimentService;
        this.llmClient = llmClient;
        this.historyService = historyService;
    }

    /**
     * 生成分析报告
     *
     * @param topic 报告主题，可为空
     */
    public Map<String, Object> generate(String topic) throws Exception {
        long t0 = System.currentTimeMillis();
        llmClient.ensureAvailable();

        // ---------- 1. 采集统计数据 ----------
        List<Document> docs = documentRepository.findAllByDeletedFalse();
        Map<String, Integer> categoryDist = new LinkedHashMap<>();
        Map<String, Integer> sourceDist = new LinkedHashMap<>();
        for (Document d : docs) {
            categoryDist.merge(d.getCategory() == null ? "未分类" : d.getCategory(), 1, Integer::sum);
            sourceDist.merge(d.getSource() == null ? "未知" : d.getSource(), 1, Integer::sum);
        }
        sortByValueDesc(categoryDist);
        sortByValueDesc(sourceDist);

        // ---------- 2. 抽样情感分析 ----------
        Map<String, Integer> sentimentDist = new LinkedHashMap<>();
        sentimentDist.put("正向", 0);
        sentimentDist.put("负向", 0);
        sentimentDist.put("中性", 0);
        int sampled = 0;
        // 优先抽评价类文本：通知公告多为客观表述，情感中性，抽不到正负向
        List<Document> pool = new ArrayList<>();
        for (Document d : docs) {
            String c = d.getCategory() == null ? "" : d.getCategory();
            if (c.contains("评价") || c.contains("评论")) {
                pool.add(d);
            }
        }
        if (pool.size() < 10) {
            pool = docs;
        }
        // 评价类样本不足 40 条时，从其余文档按步长补足，保证抽样量稳定
        if (pool.size() < SENTIMENT_SAMPLE) {
            int gap = SENTIMENT_SAMPLE - pool.size();
            int stepAll = Math.max(1, docs.size() / Math.max(gap, 1));
            for (int i = 0; i < docs.size() && pool.size() < SENTIMENT_SAMPLE; i += stepAll) {
                if (!pool.contains(docs.get(i))) {
                    pool.add(docs.get(i));
                }
            }
        }
        int stepPool = Math.max(1, pool.size() / SENTIMENT_SAMPLE);
        for (int i = 0; i < pool.size() && sampled < SENTIMENT_SAMPLE; i += stepPool) {
            Document d = pool.get(i);
            Map<String, Object> s = sentimentService.analyzeSilent(d.getContent() == null ? "" : d.getContent());
            sentimentDist.merge(String.valueOf(s.get("polarity")), 1, Integer::sum);
            sampled++;
        }

        // ---------- 3. 拼装统计摘要 ----------
        StringBuilder stat = new StringBuilder();
        stat.append("语料总量：").append(docs.size()).append(" 条\n");
        stat.append("分类分布：").append(topEntries(categoryDist, 6)).append("\n");
        stat.append("来源分布：").append(topEntries(sourceDist, 5)).append("\n");
        stat.append("情感抽样（").append(sampled).append(" 条）：")
                .append("正向 ").append(sentimentDist.get("正向")).append(" 条，")
                .append("负向 ").append(sentimentDist.get("负向")).append(" 条，")
                .append("中性 ").append(sentimentDist.get("中性")).append(" 条\n");

        String topicText = (topic == null || topic.isBlank()) ? "校园多源文本整体态势" : topic;
        String userPrompt = "报告主题：" + topicText + "\n统计数据：\n" + stat;

        // ---------- 4. 模型生成结论 ----------
        long t1 = System.currentTimeMillis();
        String narrative = llmClient.chat(SYSTEM_PROMPT, userPrompt, 420, 0.3);
        long generateMs = System.currentTimeMillis() - t1;

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("topic", topicText);
        result.put("docTotal", docs.size());
        result.put("categoryDist", categoryDist);
        result.put("sourceDist", sourceDist);
        result.put("sentimentDist", sentimentDist);
        result.put("sentimentSample", sampled);
        result.put("statistics", stat.toString());
        result.put("report", narrative.trim());
        result.put("generateMs", generateMs);
        result.put("costMs", System.currentTimeMillis() - t0);
        historyService.recordReport(topicText, narrative.trim(), "[\"统计\",\"情感抽样\",\"大模型生成\"]");
        return result;
    }

    private String topEntries(Map<String, Integer> map, int n) {
        List<String> parts = new ArrayList<>();
        int i = 0;
        for (Map.Entry<String, Integer> e : map.entrySet()) {
            if (i++ >= n) {
                break;
            }
            parts.add(e.getKey() + " " + e.getValue() + " 条");
        }
        return String.join("，", parts);
    }

    private void sortByValueDesc(Map<String, Integer> map) {
        List<Map.Entry<String, Integer>> list = new ArrayList<>(map.entrySet());
        list.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        map.clear();
        for (Map.Entry<String, Integer> e : list) {
            map.put(e.getKey(), e.getValue());
        }
    }

    /** 统计结构预览（不调用模型，用于页面初始化） */
    public Map<String, Object> preview() {
        List<Document> docs = documentRepository.findAllByDeletedFalse();
        Map<String, Integer> categoryDist = new HashMap<>();
        for (Document d : docs) {
            categoryDist.merge(d.getCategory() == null ? "未分类" : d.getCategory(), 1, Integer::sum);
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("docTotal", docs.size());
        m.put("categoryDist", categoryDist);
        return m;
    }
}
