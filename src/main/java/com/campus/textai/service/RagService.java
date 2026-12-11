package com.campus.textai.service;

import com.campus.textai.entity.Document;
import com.campus.textai.nlp.index.LuceneIndexService;
import com.campus.textai.nlp.llm.LlmClient;
import com.campus.textai.repository.DocumentRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * RAG 检索增强问答服务
 * <p>
 * 流程：BM25 召回 -> 取原文片段 -> 拼装提示词 -> 本地大模型生成
 * 与"直接转发 API"的区别在于：答案是严格基于检索到的校内语料生成的，
 * 检索为空时明确拒答，避免模型自由发挥。
 */
@Service
public class RagService {

    private static final String SYSTEM_PROMPT =
            "你是重庆财经学院的校园智能助手「知析」。"
                    + "请严格依据下面提供的【参考资料】回答用户问题，"
                    + "如果资料中没有相关信息，就直接说「知识库中暂未找到相关内容」，不要编造。"
                    + "回答要简短、口语化，控制在 150 字以内。";

    /** 每篇文档送入模型的正文长度上限 */
    private static final int DOC_CHARS = 350;

    private final LuceneIndexService luceneIndexService;
    private final DocumentRepository documentRepository;
    private final LlmClient llmClient;
    private final HistoryService historyService;

    public RagService(LuceneIndexService luceneIndexService,
                      DocumentRepository documentRepository,
                      LlmClient llmClient,
                      HistoryService historyService) {
        this.luceneIndexService = luceneIndexService;
        this.documentRepository = documentRepository;
        this.llmClient = llmClient;
        this.historyService = historyService;
    }

    /**
     * 检索增强问答
     *
     * @param question 用户问题
     * @param topK     召回文档数
     */
    public Map<String, Object> ask(String question, int topK) throws Exception {
        long t0 = System.currentTimeMillis();
        llmClient.ensureAvailable();

        long t1 = System.currentTimeMillis();
        List<Map<String, Object>> hits = luceneIndexService.search(question, topK);
        long retrieveMs = System.currentTimeMillis() - t1;

        // 同一模板的多个日期版本（标题只差“（X月X日）”）会占满召回位，
        // 这里按去掉日期后缀的规范标题去重，让参考资料覆盖更多不同文档
        List<Map<String, Object>> uniqueHits = new ArrayList<>();
        Set<String> seenTitles = new HashSet<>();
        for (Map<String, Object> hit : hits) {
            String normalized = String.valueOf(hit.get("title"))
                    .replaceAll("（\\s*\\d{1,2}月\\d{1,2}日\\s*）", "").trim();
            if (seenTitles.add(normalized)) {
                uniqueHits.add(hit);
            }
        }
        hits = uniqueHits;

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("question", question);
        result.put("retrieved", hits.size());
        result.put("retrieveMs", retrieveMs);

        if (hits.isEmpty()) {
            result.put("answer", "知识库中暂未找到与「" + question + "」相关的内容，请换个问法试试。");
            result.put("sources", new ArrayList<>());
            long cost = System.currentTimeMillis() - t0;
            result.put("costMs", cost);
            historyService.recordQa(question, "知识库中暂未找到相关内容", new ArrayList<>(), (int) cost);
            return result;
        }

        // 拼装参考资料：优先用 BM25 排序靠前的文档正文
        StringBuilder context = new StringBuilder();
        List<Map<String, Object>> sources = new ArrayList<>();
        for (int i = 0; i < hits.size(); i++) {
            Map<String, Object> hit = hits.get(i);
            String docId = String.valueOf(hit.get("docId"));
            String title = String.valueOf(hit.get("title"));
            String content = "";
            try {
                Document doc = documentRepository.findById(Long.parseLong(docId)).orElse(null);
                if (doc != null && doc.getContent() != null) {
                    content = doc.getContent();
                }
            } catch (Exception ignore) {
                // 文档查不到时退化为检索片段
            }
            if (content.isEmpty()) {
                content = String.valueOf(hit.get("snippet"));
            }
            if (content.length() > DOC_CHARS) {
                content = content.substring(0, DOC_CHARS) + "…";
            }

            context.append("【资料").append(i + 1).append("】").append(title).append("：")
                    .append(content).append("\n");

            Map<String, Object> src = new LinkedHashMap<>();
            src.put("docId", docId);
            src.put("title", title);
            src.put("score", hit.get("score"));
            sources.add(src);
        }

        String userPrompt = "【参考资料】\n" + context + "\n用户问题：" + question;
        long t2 = System.currentTimeMillis();
        String answer = llmClient.chat(SYSTEM_PROMPT, userPrompt, 220, 0.2);
        long generateMs = System.currentTimeMillis() - t2;

        result.put("answer", answer.trim());
        result.put("sources", sources);
        result.put("generateMs", generateMs);
        result.put("costMs", System.currentTimeMillis() - t0);
        historyService.recordQa(question, answer.trim(), sources, (int) generateMs);
        return result;
    }

    /** 大模型可用性，供前端提示 */
    public Map<String, Object> status() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("llm", llmClient.info());
        return m;
    }
}
