package com.campus.textai.service;

import com.campus.textai.nlp.llm.LlmClient;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 文本摘要服务：TextRank 抽取式摘要 + 本地大模型生成式摘要
 * <p>
 * 抽取式：把句子当节点、句子相似度当边权，用 PageRank 迭代选出"信息最居中"的句子，
 * 优点是不改写原文、可溯源，适合通知公告类文本。
 * 生成式：把原文交给本地 Qwen 模型改写压缩，语言更通顺，但耗时较长。
 */
@Service
public class SummaryService {

    private static final Set<String> STOP_WORDS = new HashSet<>(Arrays.asList(
            "的", "了", "和", "是", "在", "我", "有", "就", "不", "人", "都", "一", "上", "也",
            "很", "到", "说", "要", "去", "你", "会", "着", "没有", "这", "那", "他", "们",
            "与", "及", "等", "为", "对", "以", "并", "而", "但", "或", "被", "把", "让",
            "请", "如", "则", "即", "又", "再", "还", "更", "最", "进行", "相关", "有关", "如下"
    ));

    private final SegmentService segmentService;
    private final LlmClient llmClient;
    private final HistoryService historyService;

    public SummaryService(SegmentService segmentService, LlmClient llmClient,
                          HistoryService historyService) {
        this.segmentService = segmentService;
        this.llmClient = llmClient;
        this.historyService = historyService;
    }

    /**
     * TextRank 抽取式摘要
     */
    public Map<String, Object> extract(String text, int topN) {
        long t0 = System.currentTimeMillis();
        List<String> sentences = splitSentences(text);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("text", text);
        result.put("sentenceTotal", sentences.size());

        if (sentences.size() <= topN) {
            result.put("summary", text.trim());
            result.put("selected", new ArrayList<>());
            result.put("compressRate", 0.0);
            long cost = System.currentTimeMillis() - t0;
            result.put("costMs", cost);
            historyService.recordSummary("EXTRACT", text.trim(), (int) cost, null);
            return result;
        }

        // 句向量：去停用词后的词频
        List<Map<String, Double>> vectors = new ArrayList<>();
        for (String s : sentences) {
            vectors.add(vectorize(s));
        }

        int n = sentences.size();
        double[][] sim = new double[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                double d = cosine(vectors.get(i), vectors.get(j));
                sim[i][j] = d;
                sim[j][i] = d;
            }
        }

        // TextRank 迭代
        final double damping = 0.85;
        double[] score = new double[n];
        Arrays.fill(score, 1.0);
        for (int iter = 0; iter < 30; iter++) {
            double[] next = new double[n];
            for (int i = 0; i < n; i++) {
                double sum = 0.0;
                for (int j = 0; j < n; j++) {
                    if (i == j || sim[j][i] <= 0) {
                        continue;
                    }
                    double outSum = 0.0;
                    for (int k = 0; k < n; k++) {
                        if (k != j) {
                            outSum += sim[j][k];
                        }
                    }
                    if (outSum > 0) {
                        sum += sim[j][i] / outSum * score[j];
                    }
                }
                next[i] = (1 - damping) + damping * sum;
            }
            score = next;
        }

        // 选分最高的 topN 句，再按原序还原
        List<int[]> ranked = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            ranked.add(new int[]{i, (int) Math.round(score[i] * 10000)});
        }
        ranked.sort((a, b) -> Integer.compare(b[1], a[1]));
        List<Integer> picked = new ArrayList<>();
        for (int i = 0; i < Math.min(topN, ranked.size()); i++) {
            picked.add(ranked.get(i)[0]);
        }
        picked.sort(Integer::compare);

        StringBuilder summary = new StringBuilder();
        List<Map<String, Object>> selected = new ArrayList<>();
        for (int idx : picked) {
            summary.append(sentences.get(idx)).append("。");
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("index", idx);
            m.put("sentence", sentences.get(idx));
            m.put("score", Math.round(score[idx] * 10000) / 10000.0);
            selected.add(m);
        }

        result.put("summary", summary.toString());
        result.put("selected", selected);
        result.put("compressRate", Math.round((1 - (double) summary.length() / text.length()) * 10000) / 10000.0);
        long cost = System.currentTimeMillis() - t0;
        result.put("costMs", cost);
        historyService.recordSummary("EXTRACT", summary.toString(), (int) cost, null);
        return result;
    }

    /**
     * 生成式摘要：交给本地大模型改写
     */
    public Map<String, Object> generate(String text, int maxWords) throws Exception {
        long t0 = System.currentTimeMillis();
        llmClient.ensureAvailable();
        String system = "你是校园文本编辑助手，擅长把冗长的通知、新闻压缩成简洁摘要。"
                + "要求：只输出摘要正文，不要任何解释、标题或前缀。";
        String user = "请把下面这段校园文本压缩成不超过 " + maxWords + " 字的摘要：\n\n" + text;
        String answer = llmClient.chat(system, user, 400, 0.3);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("text", text);
        result.put("summary", answer.trim());
        result.put("originLength", text.length());
        result.put("summaryLength", answer.trim().length());
        long cost = System.currentTimeMillis() - t0;
        result.put("costMs", cost);
        historyService.recordSummary("ABSTRACT", answer.trim(), (int) cost, null);
        return result;
    }

    /** 按中文标点切句，过滤过短片段 */
    private List<String> splitSentences(String text) {
        List<String> list = new ArrayList<>();
        for (String s : text.split("[。！？!?\\n]+")) {
            String t = s.trim();
            if (t.length() >= 4) {
                list.add(t);
            }
        }
        return list;
    }

    private Map<String, Double> vectorize(String sentence) {
        Map<String, Double> v = new HashMap<>();
        for (String w : segmentService.jiebaWords(sentence)) {
            String t = w.trim();
            if (t.length() < 2 || STOP_WORDS.contains(t)) {
                continue;
            }
            v.merge(t, 1.0, Double::sum);
        }
        return v;
    }

    private double cosine(Map<String, Double> a, Map<String, Double> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return 0.0;
        }
        double dot = 0.0;
        for (Map.Entry<String, Double> e : a.entrySet()) {
            Double other = b.get(e.getKey());
            if (other != null) {
                dot += e.getValue() * other;
            }
        }
        double na = 0.0;
        for (double d : a.values()) {
            na += d * d;
        }
        double nb = 0.0;
        for (double d : b.values()) {
            nb += d * d;
        }
        if (na == 0 || nb == 0) {
            return 0.0;
        }
        return dot / (Math.sqrt(na) * Math.sqrt(nb));
    }
}
