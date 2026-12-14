package com.campus.textai.业务层;

import com.campus.textai.实体.文档;
import com.campus.textai.数据访问.文档仓库;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * 文本文本聚类服务：TF-IDF 向量 + KMeans（余弦距离）
 * <p>
 * 全流程无监督，不需要人工标注。聚类结果可用于发现语料中未被分类标签覆盖的
 * 潜在主题，也可作为"知识库主题发现"的可视化依据。
 */
@Service
public class 文本聚类服务 {

    private static final Set<String> STOP_WORDS = new HashSet<>(Arrays.asList(
            "的", "了", "和", "是", "在", "我", "有", "就", "不", "人", "都", "一", "上", "也",
            "很", "到", "说", "要", "去", "你", "会", "着", "没有", "这", "那", "他", "们",
            "与", "及", "等", "为", "对", "以", "并", "而", "但", "或", "被", "把", "让",
            "请", "如", "则", "即", "又", "再", "还", "更", "最", "进行", "相关", "有关"
    ));

    /** 词表上限 */
    private static final int MAX_VOCAB = 1000;
    /** 词的最低全库出现次数 */
    private static final int MIN_DF = 3;
    /** 固定随机种子，保证每次运行结果可复现（答辩演示需要） */
    private static final long SEED = 20261201L;

    private final 文档仓库 documentRepository;
    private final 分词工作台服务 segmentService;
    private final 分析历史服务 historyService;

    public 文本聚类服务(文档仓库 documentRepository, 分词工作台服务 segmentService,
                          分析历史服务 historyService) {
        this.documentRepository = documentRepository;
        this.segmentService = segmentService;
        this.historyService = historyService;
    }

    /**
     * 执行聚类
     *
     * @param k        簇数量
     * @param topWords 每个簇展示的关键词数量
     */
    public Map<String, Object> run(int k, int topWords) {
        long t0 = System.currentTimeMillis();
        List<文档> docs = documentRepository.findAllByDeletedFalse();
        if (docs.isEmpty()) {
            throw new IllegalArgumentException("语料库为空，请先导入语料");
        }
        int realK = Math.max(2, Math.min(k, Math.min(docs.size(), 20)));

        // ---------- 1. 分词与全局文档频率 ----------
        List<List<String>> tokenized = new ArrayList<>(docs.size());
        Map<String, Integer> df = new HashMap<>();
        for (文档 d : docs) {
            List<String> words = tokenize((d.getTitle() == null ? "" : d.getTitle()) + " "
                    + (d.getContent() == null ? "" : d.getContent()));
            tokenized.add(words);
            for (String w : new HashSet<>(words)) {
                df.merge(w, 1, Integer::sum);
            }
        }

        // ---------- 2. 构建词表 ----------
        List<Map.Entry<String, Integer>> entries = new ArrayList<>(df.entrySet());
        entries.removeIf(e -> e.getValue() < MIN_DF);
        entries.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        Set<String> vocab = new HashSet<>();
        for (int i = 0; i < Math.min(entries.size(), MAX_VOCAB); i++) {
            vocab.add(entries.get(i).getKey());
        }

        // ---------- 3. 文档向量化（TF-IDF + L2 归一化） ----------
        List<Map<String, Double>> vectors = new ArrayList<>(docs.size());
        for (List<String> words : tokenized) {
            Map<String, Double> vec = tfidfVector(words, vocab, df, docs.size());
            vectors.add(normalize(vec));
        }

        // ---------- 4. KMeans 迭代 ----------
        List<Map<String, Double>> centers = initCenters(vectors, realK);
        int[] assign = new int[vectors.size()];
        Arrays.fill(assign, -1);
        int iterUsed = 0;
        for (int iter = 0; iter < 25; iter++) {
            iterUsed = iter + 1;
            boolean changed = false;

            for (int i = 0; i < vectors.size(); i++) {
                double best = -Double.MAX_VALUE;
                int bestC = 0;
                for (int c = 0; c < realK; c++) {
                    double sim = dot(vectors.get(i), centers.get(c));
                    if (sim > best) {
                        best = sim;
                        bestC = c;
                    }
                }
                if (assign[i] != bestC) {
                    assign[i] = bestC;
                    changed = true;
                }
            }

            // 更新中心：簇内向量求和后归一化
            List<Map<String, Double>> nextCenters = new ArrayList<>();
            for (int c = 0; c < realK; c++) {
                Map<String, Double> sum = new HashMap<>();
                int count = 0;
                for (int i = 0; i < vectors.size(); i++) {
                    if (assign[i] == c) {
                        count++;
                        for (Map.Entry<String, Double> e : vectors.get(i).entrySet()) {
                            sum.merge(e.getKey(), e.getValue(), Double::sum);
                        }
                    }
                }
                if (count == 0) {
                    // 空簇：随机挑一个文档向量作为新中心，避免簇消失
                    nextCenters.add(vectors.get((int) (Math.random() * vectors.size())));
                } else {
                    for (Map.Entry<String, Double> e : sum.entrySet()) {
                        e.setValue(e.getValue() / count);
                    }
                    nextCenters.add(normalize(sum));
                }
            }
            centers = nextCenters;
            if (!changed && iter > 0) {
                break;
            }
        }

        // ---------- 5. 组装结果 ----------
        List<Map<String, Object>> clusters = new ArrayList<>();
        for (int c = 0; c < realK; c++) {
            List<Integer> members = new ArrayList<>();
            for (int i = 0; i < assign.length; i++) {
                if (assign[i] == c) {
                    members.add(i);
                }
            }

            List<Map<String, Object>> topWordList = new ArrayList<>();
            Map<String, Double> center = centers.get(c);
            List<Map.Entry<String, Double>> sorted = new ArrayList<>(center.entrySet());
            sorted.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
            for (int i = 0; i < Math.min(topWords, sorted.size()); i++) {
                Map<String, Object> w = new LinkedHashMap<>();
                w.put("word", sorted.get(i).getKey());
                w.put("weight", Math.round(sorted.get(i).getValue() * 10000) / 10000.0);
                topWordList.add(w);
            }

            Map<String, Integer> catCount = new LinkedHashMap<>();
            List<String> samples = new ArrayList<>();
            List<Map<String, Object>> memberList = new ArrayList<>();
            for (int idx : members) {
                文档 d = docs.get(idx);
                catCount.merge(d.getCategory() == null ? "未分类" : d.getCategory(), 1, Integer::sum);
                if (samples.size() < 3) {
                    samples.add(d.getTitle() == null ? "（无标题）" : d.getTitle());
                }
                // 簇内每一条都带上编号和标题，前端点开就能看全文
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("docId", d.getId());
                m.put("title", d.getTitle() == null ? "（无标题）" : d.getTitle());
                m.put("category", d.getCategory() == null ? "未分类" : d.getCategory());
                memberList.add(m);
            }

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("clusterId", c);
            row.put("size", members.size());
            row.put("topWords", topWordList);
            row.put("categories", catCount);
            row.put("samples", samples);
            row.put("members", memberList);
            clusters.add(row);
        }
        clusters.sort((a, b) -> Integer.compare((int) b.get("size"), (int) a.get("size")));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("k", realK);
        result.put("docTotal", docs.size());
        result.put("vocabSize", vocab.size());
        result.put("iterations", iterUsed);
        result.put("clusters", clusters);
        result.put("costMs", System.currentTimeMillis() - t0);
        historyService.recordCluster(realK, docs.size(), System.currentTimeMillis() - t0);
        return result;
    }

    /** 用 k-means++ 思路挑初始中心，减少随机初始化导致的空簇 */
    private List<Map<String, Double>> initCenters(List<Map<String, Double>> vectors, int k) {
        Random random = new Random(SEED);
        List<Map<String, Double>> centers = new ArrayList<>();
        centers.add(vectors.get(random.nextInt(vectors.size())));

        for (int c = 1; c < k; c++) {
            double[] dist = new double[vectors.size()];
            double total = 0.0;
            for (int i = 0; i < vectors.size(); i++) {
                double maxSim = -Double.MAX_VALUE;
                for (Map<String, Double> center : centers) {
                    double sim = dot(vectors.get(i), center);
                    if (sim > maxSim) {
                        maxSim = sim;
                    }
                }
                // 离已有中心越远（相似度越低）越可能被选中
                dist[i] = Math.max(0, 1.0 - maxSim);
                total += dist[i];
            }
            if (total <= 0) {
                centers.add(vectors.get(random.nextInt(vectors.size())));
                continue;
            }

            double target = random.nextDouble() * total;
            double acc = 0.0;
            int chosen = vectors.size() - 1;
            for (int i = 0; i < dist.length; i++) {
                acc += dist[i];
                if (acc >= target) {
                    chosen = i;
                    break;
                }
            }
            centers.add(vectors.get(chosen));
        }
        return centers;
    }

    private Map<String, Double> tfidfVector(List<String> words, Set<String> vocab,
                                            Map<String, Integer> df, int corpusSize) {
        Map<String, Integer> tf = new HashMap<>();
        for (String w : words) {
            if (vocab.contains(w)) {
                tf.merge(w, 1, Integer::sum);
            }
        }
        Map<String, Double> vec = new HashMap<>();
        int total = words.size();
        for (Map.Entry<String, Integer> e : tf.entrySet()) {
            double tfScore = (double) e.getValue() / Math.max(1, total);
            double idf = Math.log((corpusSize + 1.0) / (df.getOrDefault(e.getKey(), 1) + 1.0)) + 1.0;
            vec.put(e.getKey(), tfScore * idf);
        }
        return vec;
    }

    private Map<String, Double> normalize(Map<String, Double> vec) {
        double norm = 0.0;
        for (double v : vec.values()) {
            norm += v * v;
        }
        if (norm <= 0) {
            return vec;
        }
        double len = Math.sqrt(norm);
        for (Map.Entry<String, Double> e : vec.entrySet()) {
            e.setValue(e.getValue() / len);
        }
        return vec;
    }

    private double dot(Map<String, Double> a, Map<String, Double> b) {
        if (a.size() > b.size()) {
            return dot(b, a);
        }
        double sum = 0.0;
        for (Map.Entry<String, Double> e : a.entrySet()) {
            Double other = b.get(e.getKey());
            if (other != null) {
                sum += e.getValue() * other;
            }
        }
        return sum;
    }

    private List<String> tokenize(String text) {
        List<String> words = new ArrayList<>();
        for (String w : segmentService.jiebaWords(text)) {
            String t = w == null ? "" : w.trim();
            if (t.length() < 2 || STOP_WORDS.contains(t)) {
                continue;
            }
            boolean hasLetter = false;
            for (int i = 0; i < t.length(); i++) {
                if (Character.isLetter(t.charAt(i))) {
                    hasLetter = true;
                    break;
                }
            }
            if (hasLetter) {
                words.add(t);
            }
        }
        return words;
    }
}
