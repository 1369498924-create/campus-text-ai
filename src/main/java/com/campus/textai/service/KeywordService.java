package com.campus.textai.service;

import com.campus.textai.entity.Document;
import com.campus.textai.repository.DocumentRepository;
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
 * 关键词提取服务：TF-IDF 与 TextRank 双算法对照
 * <p>
 * 两种算法共用同一套分词与停用词过滤，保证对照公平：
 * - TF-IDF：统计"词在本文的重要性"与"词在全库的稀有性"
 * - TextRank：基于词共现图做 PageRank 迭代，衡量词的居中程度
 */
@Service
public class KeywordService {

    /** 中文通用停用词 + 校园文本高频无意义词 */
    private static final Set<String> STOP_WORDS = new HashSet<>(Arrays.asList(
            "的", "了", "和", "是", "在", "我", "有", "就", "不", "人", "都", "一", "一个", "上", "也", "很",
            "到", "说", "要", "去", "你", "会", "着", "没有", "看", "好", "自己", "这", "那", "他", "她",
            "它", "们", "与", "及", "等", "为", "对", "以", "并", "而", "但", "或", "被", "把", "让", "给",
            "从", "向", "于", "之", "其", "该", "此", "各", "本", "将", "已", "可", "能", "应", "需", "请",
            "如", "若", "则", "即", "又", "再", "还", "更", "最", "非常", "十分", "进行", "相关", "有关",
            "方面", "情况", "问题", "工作", "事项", "通知", "关于", "根据", "按照", "通过", "同时", "以及",
            "我们", "你们", "他们", "大家", "同学", "老师", "学校", "学院", "时间", "方式", "要求", "内容",
            "不予", "日前", "目前", "本次", "以下", "以上", "如下", "务必", "严格", "认真", "组织", "开展",
            "落实", "加强", "做好", "确保", "切实", "进一步", "不断", "持续", "深入", "积极", "全面", "及时",
            "需将", "应于", "学生", "各学院", "相关部门", "有关单位"
    ));

    private final SegmentService segmentService;
    private final DocumentRepository documentRepository;
    private final HistoryService historyService;

    /** 全库文档频率（DF）缓存，首次使用时惰性构建 */
    private volatile Map<String, Integer> dfMap;
    private volatile int corpusSize;
    private volatile long builtAt;

    public KeywordService(SegmentService segmentService, DocumentRepository documentRepository,
                          HistoryService historyService) {
        this.segmentService = segmentService;
        this.documentRepository = documentRepository;
        this.historyService = historyService;
    }

    /**
     * 关键词提取主入口
     *
     * @param text 待分析文本
     * @param topN 每个算法返回的关键词数量
     */
    public Map<String, Object> extract(String text, int topN) {
        long t0 = System.currentTimeMillis();
        List<String> words = filterWords(segmentService.jiebaWords(text));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("text", text);
        result.put("wordTotal", words.size());

        long t1 = System.currentTimeMillis();
        List<Map<String, Object>> tfidfList = tfidf(words, topN);
        long tfidfMs = System.currentTimeMillis() - t1;

        long t2 = System.currentTimeMillis();
        List<Map<String, Object>> textRankList = textRank(words, topN);
        long textRankMs = System.currentTimeMillis() - t2;

        result.put("tfidf", tfidfList);
        result.put("textrank", textRankList);
        result.put("tfidfMs", tfidfMs);
        result.put("textrankMs", textRankMs);
        result.put("merged", merge(tfidfList, textRankList, topN));
        result.put("costMs", System.currentTimeMillis() - t0);
        historyService.recordKeyword(result, topN);
        return result;
    }

    /** 过滤停用词、单字、纯数字与标点，只保留有语义的词 */
    private List<String> filterWords(List<String> raw) {
        List<String> words = new ArrayList<>();
        for (String w : raw) {
            String t = w == null ? "" : w.trim();
            if (t.length() < 2 || STOP_WORDS.contains(t)) {
                continue;
            }
            // 必须含汉字或字母，过滤纯符号与纯数字
            boolean hasLetter = false;
            for (int i = 0; i < t.length(); i++) {
                char c = t.charAt(i);
                if (Character.isLetter(c)) {
                    hasLetter = true;
                    break;
                }
            }
            if (!hasLetter) {
                continue;
            }
            words.add(t);
        }
        return words;
    }

    /**
     * TF-IDF 算法
     * TF = 词在文中出现次数 / 文中总词数
     * IDF = log((N+1) / (df+1)) + 1，N 为全库文档数，df 为包含该词的文档数
     */
    private List<Map<String, Object>> tfidf(List<String> words, int topN) {
        Map<String, Integer> tf = new HashMap<>();
        for (String w : words) {
            tf.merge(w, 1, Integer::sum);
        }
        ensureCorpusStat();

        int total = words.size();
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map.Entry<String, Integer> e : tf.entrySet()) {
            int count = e.getValue();
            int df = dfMap.getOrDefault(e.getKey(), 0);
            double tfScore = total == 0 ? 0 : (double) count / total;
            double idf = Math.log((corpusSize + 1.0) / (df + 1.0)) + 1.0;
            double score = tfScore * idf;

            Map<String, Object> m = new LinkedHashMap<>();
            m.put("word", e.getKey());
            m.put("count", count);
            m.put("df", df);
            m.put("tf", Math.round(tfScore * 10000) / 10000.0);
            m.put("idf", Math.round(idf * 10000) / 10000.0);
            m.put("score", Math.round(score * 10000) / 10000.0);
            list.add(m);
        }
        list.sort((a, b) -> Double.compare((double) b.get("score"), (double) a.get("score")));
        return list.size() > topN ? new ArrayList<>(list.subList(0, topN)) : list;
    }

    /**
     * TextRank 算法
     * 构建词共现图（窗口内任意两词连边），按 PageRank 公式迭代至收敛
     */
    private List<Map<String, Object>> textRank(List<String> words, int topN) {
        int n = words.size();
        if (n == 0) {
            return new ArrayList<>();
        }
        final int window = 4;
        final double damping = 0.85;
        final int maxIter = 30;

        // 邻接表：每个词连接到的词集合（去重，避免高频词霸屏）
        Map<String, Set<String>> graph = new HashMap<>();
        for (int i = 0; i < n; i++) {
            String wi = words.get(i);
            graph.computeIfAbsent(wi, k -> new HashSet<>());
            for (int j = i + 1; j < Math.min(n, i + window); j++) {
                String wj = words.get(j);
                if (wi.equals(wj)) {
                    continue;
                }
                graph.computeIfAbsent(wj, k -> new HashSet<>());
                graph.get(wi).add(wj);
                graph.get(wj).add(wi);
            }
        }

        int vertex = graph.size();
        Map<String, Double> score = new HashMap<>();
        for (String k : graph.keySet()) {
            score.put(k, 1.0);
        }

        for (int iter = 0; iter < maxIter; iter++) {
            Map<String, Double> next = new HashMap<>();
            for (Map.Entry<String, Set<String>> e : graph.entrySet()) {
                double sum = 0.0;
                for (String nb : e.getValue()) {
                    int deg = graph.get(nb).size();
                    if (deg > 0) {
                        sum += score.get(nb) / deg;
                    }
                }
                next.put(e.getKey(), (1 - damping) + damping * sum);
            }
            score = next;
        }

        // 归一化到 0~1，便于与 TF-IDF 权重合成
        double max = score.values().stream().mapToDouble(Double::doubleValue).max().orElse(1.0);
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map.Entry<String, Double> e : score.entrySet()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("word", e.getKey());
            m.put("score", Math.round(e.getValue() / max * 10000) / 10000.0);
            m.put("degree", graph.get(e.getKey()).size());
            list.add(m);
        }
        list.sort((a, b) -> Double.compare((double) b.get("score"), (double) a.get("score")));
        if (list.size() > vertex) {
            list = new ArrayList<>(list.subList(0, vertex));
        }
        return list.size() > topN ? new ArrayList<>(list.subList(0, topN)) : list;
    }

    /** 合成两路结果：各自归一化后等权相加 */
    private List<Map<String, Object>> merge(List<Map<String, Object>> tfidfList,
                                            List<Map<String, Object>> textRankList,
                                            int topN) {
        Map<String, Double> merged = new HashMap<>();
        Map<String, String> source = new LinkedHashMap<>();

        normalizeAndAdd(tfidfList, "score", merged, source, "TF-IDF");
        normalizeAndAdd(textRankList, "score", merged, source, "TextRank");

        List<Map<String, Object>> list = new ArrayList<>();
        for (Map.Entry<String, Double> e : merged.entrySet()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("word", e.getKey());
            m.put("score", Math.round(e.getValue() / 2 * 10000) / 10000.0);
            m.put("source", source.get(e.getKey()));
            list.add(m);
        }
        list.sort((a, b) -> Double.compare((double) b.get("score"), (double) a.get("score")));
        return list.size() > topN ? new ArrayList<>(list.subList(0, topN)) : list;
    }

    private void normalizeAndAdd(List<Map<String, Object>> src, String scoreKey,
                                 Map<String, Double> target, Map<String, String> source, String tag) {
        if (src.isEmpty()) {
            return;
        }
        double max = src.stream().mapToDouble(m -> (double) m.get(scoreKey)).max().orElse(1.0);
        if (max <= 0) {
            max = 1.0;
        }
        for (Map<String, Object> m : src) {
            String w = (String) m.get("word");
            double s = (double) m.get(scoreKey) / max;
            target.merge(w, s, Double::sum);
            source.merge(w, tag, (a, b) -> "双算法");
        }
    }

    /** 惰性构建全库文档频率统计（501 条文档，毫秒级完成） */
    private synchronized void ensureCorpusStat() {
        if (dfMap != null) {
            return;
        }
        Map<String, Integer> df = new HashMap<>();
        List<Document> docs = documentRepository.findAllByDeletedFalse();
        int size = 0;
        for (Document d : docs) {
            String content = (d.getTitle() == null ? "" : d.getTitle()) + " "
                    + (d.getContent() == null ? "" : d.getContent());
            List<String> words = filterWords(segmentService.jiebaWords(content));
            Set<String> uniq = new HashSet<>(words);
            for (String w : uniq) {
                df.merge(w, 1, Integer::sum);
            }
            size++;
        }
        dfMap = df;
        corpusSize = size;
        builtAt = System.currentTimeMillis();
    }

    /** 供健康检查展示：缓存是否就绪 */
    public Map<String, Object> stat() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("corpusSize", corpusSize);
        m.put("vocabulary", dfMap == null ? 0 : dfMap.size());
        m.put("builtAt", builtAt);
        return m;
    }
}
