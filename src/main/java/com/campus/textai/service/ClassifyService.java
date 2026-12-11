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
import java.util.Random;
import java.util.Set;

/**
 * 文本分类服务：多项式朴素贝叶斯（Multinomial Naive Bayes）
 * <p>
 * 训练集直接来自库内已标注语料（document.category），无需外部标注数据。
 * 特征为词袋：jieba 分词 + 停用词过滤，取全库高频词构成词表。
 * 使用拉普拉斯平滑避免零概率，用对数空间相加避免浮点下溢。
 * 另外提供留出法评估，输出准确率、精确率、召回率、F1 与混淆矩阵。
 */
@Service
public class ClassifyService {

    private static final Set<String> STOP_WORDS = new HashSet<>(Arrays.asList(
            "的", "了", "和", "是", "在", "我", "有", "就", "不", "人", "都", "一", "上", "也", "很",
            "到", "说", "要", "去", "你", "会", "着", "没有", "看", "好", "自己", "这", "那", "他",
            "们", "与", "及", "等", "为", "对", "以", "并", "而", "但", "或", "被", "把", "让", "给",
            "从", "向", "于", "之", "其", "该", "此", "各", "本", "将", "已", "可", "能", "应", "需",
            "请", "如", "若", "则", "即", "又", "再", "还", "更", "最", "非常", "进行", "相关", "有关"
    ));

    /** 词表上限，控制内存与训练时间 */
    private static final int MAX_VOCAB = 3000;
    /** 词的最低全库出现次数，过滤噪声词 */
    private static final int MIN_DF = 2;
    /** 评估时的固定随机种子，保证结果可复现 */
    private static final long EVAL_SEED = 20261201L;

    private final SegmentService segmentService;
    /** softmax 温度：>1 让置信度分布更平缓，避免朴素贝叶斯算出的 100% 不真实 */
    private static final double SOFTMAX_TEMPERATURE = 3.0;

    private final DocumentRepository documentRepository;
    private final HistoryService historyService;

    private volatile Model model;

    public ClassifyService(SegmentService segmentService, DocumentRepository documentRepository,
                           HistoryService historyService) {
        this.segmentService = segmentService;
        this.documentRepository = documentRepository;
        this.historyService = historyService;
    }

    /** 训练好的模型结构 */
    private static class Model {
        int docTotal;
        int vocabSize;
        Set<String> vocab;
        Map<String, CatStat> cats;
        long trainedAt;
        int featureDocs;
    }

    private static class CatStat {
        int docCount;
        long tokenTotal;
        Map<String, Integer> wordCount = new HashMap<>();
    }

    /**
     * 用库内语料训练朴素贝叶斯模型（同步方法，避免并发重复训练）
     */
    public synchronized Map<String, Object> train() {
        long t0 = System.currentTimeMillis();
        List<Document> docs = documentRepository.findAllByDeletedFalse();
        Model m = buildModel(docs);
        model = m;

        Map<String, Object> info = new LinkedHashMap<>();
        info.put("docTotal", m.docTotal);
        info.put("vocabSize", m.vocabSize);
        info.put("categories", m.cats.size());
        info.put("perCategory", perCategoryCount(m.cats));
        info.put("trainMs", System.currentTimeMillis() - t0);
        return info;
    }

    /** 用给定语料集合构建模型 */
    private Model buildModel(List<Document> docs) {
        Map<String, Integer> globalDf = new HashMap<>();
        List<List<String>> tokenized = new ArrayList<>(docs.size());
        for (Document d : docs) {
            List<String> words = tokenize((d.getTitle() == null ? "" : d.getTitle()) + " "
                    + (d.getContent() == null ? "" : d.getContent()));
            tokenized.add(words);
            for (String w : new HashSet<>(words)) {
                globalDf.merge(w, 1, Integer::sum);
            }
        }

        List<Map.Entry<String, Integer>> entries = new ArrayList<>(globalDf.entrySet());
        entries.removeIf(e -> e.getValue() < MIN_DF);
        entries.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        Set<String> vocab = new HashSet<>();
        for (int i = 0; i < Math.min(entries.size(), MAX_VOCAB); i++) {
            vocab.add(entries.get(i).getKey());
        }

        Map<String, CatStat> cats = new HashMap<>();
        int featureDocs = 0;
        for (int i = 0; i < docs.size(); i++) {
            Document d = docs.get(i);
            String label = d.getCategory() == null || d.getCategory().isBlank() ? "未分类" : d.getCategory();
            List<String> words = tokenized.get(i);
            CatStat stat = cats.computeIfAbsent(label, k -> new CatStat());
            stat.docCount++;
            featureDocs++;
            for (String w : words) {
                if (!vocab.contains(w)) {
                    continue;
                }
                stat.wordCount.merge(w, 1, Integer::sum);
                stat.tokenTotal++;
            }
        }

        Model m = new Model();
        m.docTotal = featureDocs;
        m.vocab = vocab;
        m.vocabSize = vocab.size();
        m.cats = cats;
        m.trainedAt = System.currentTimeMillis();
        m.featureDocs = featureDocs;
        return m;
    }

    private Map<String, Integer> perCategoryCount(Map<String, CatStat> cats) {
        Map<String, Integer> m = new LinkedHashMap<>();
        cats.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue().docCount, a.getValue().docCount))
                .forEach(e -> m.put(e.getKey(), e.getValue().docCount));
        return m;
    }

    /**
     * 预测文本类别：返回 Top3 候选、置信度与关键证据词
     */
    public Map<String, Object> predict(String text, int topN) {
        if (model == null) {
            train();
        }
        Map<String, Object> result = predictWith(model, text, topN);
        historyService.recordClassify(result);
        return result;
    }

    /**
     * 静默预测：只算结果，不写入分类历史。
     * <p>导入前的智能预填会频繁调用，不应该在分析历史里堆无用记录。
     */
    public Map<String, Object> predictSilent(String text, int topN) {
        if (model == null) {
            train();
        }
        return predictWith(model, text, topN);
    }

    private Map<String, Object> predictWith(Model m, String text, int topN) {
        long t0 = System.currentTimeMillis();

        List<String> words = tokenize(text);
        Map<String, Integer> tf = new HashMap<>();
        for (String w : words) {
            if (m.vocab.contains(w)) {
                tf.merge(w, 1, Integer::sum);
            }
        }

        int catCount = m.cats.size();
        List<Map<String, Object>> scores = new ArrayList<>();
        for (Map.Entry<String, CatStat> e : m.cats.entrySet()) {
            CatStat stat = e.getValue();
            double logProb = Math.log((stat.docCount + 1.0) / (m.docTotal + catCount));
            List<Map<String, Object>> evidence = new ArrayList<>();

            for (Map.Entry<String, Integer> w : tf.entrySet()) {
                int count = stat.wordCount.getOrDefault(w.getKey(), 0);
                double p = (count + 1.0) / (stat.tokenTotal + m.vocabSize);
                double contrib = w.getValue() * Math.log(p);
                logProb += contrib;
                if (contrib < 0) {
                    Map<String, Object> ev = new LinkedHashMap<>();
                    ev.put("word", w.getKey());
                    ev.put("count", count);
                    ev.put("weight", Math.round(-contrib * 10000) / 10000.0);
                    evidence.add(ev);
                }
            }
            evidence.sort((a, b) -> Double.compare((double) b.get("weight"), (double) a.get("weight")));

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("category", e.getKey());
            row.put("logProb", Math.round(logProb * 10000) / 10000.0);
            row.put("evidence", evidence.size() > 5 ? new ArrayList<>(evidence.subList(0, 5)) : evidence);
            scores.add(row);
        }

        // softmax 归一化为置信度（温度缩放 T=3，缓解朴素贝叶斯概率饱和到 1.0）
        double max = scores.stream().mapToDouble(r -> (double) r.get("logProb")).max().orElse(0.0);
        double sum = 0.0;
        for (Map<String, Object> r : scores) {
            double exp = Math.exp(((double) r.get("logProb") - max) / SOFTMAX_TEMPERATURE);
            r.put("prob", exp);
            sum += exp;
        }
        for (Map<String, Object> r : scores) {
            double prob = (double) r.get("prob") / sum;
            r.put("prob", Math.round(prob * 10000) / 10000.0);
        }
        scores.sort((a, b) -> Double.compare((double) b.get("prob"), (double) a.get("prob")));

        List<Map<String, Object>> top = scores.size() > topN
                ? new ArrayList<>(scores.subList(0, topN)) : scores;

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("text", text);
        result.put("top", top);
        result.put("label", top.get(0).get("category"));
        result.put("confidence", top.get(0).get("prob"));
        result.put("featureHit", tf.size());
        result.put("model", modelInfo());
        result.put("costMs", System.currentTimeMillis() - t0);
        return result;
    }

    /**
     * 留出法评估：按类别分层抽样，80% 训练 / 20% 测试
     * 输出准确率、宏平均精确率/召回率/F1、各类别指标与混淆矩阵
     */
    public Map<String, Object> evaluate(double testRatio) {
        long t0 = System.currentTimeMillis();
        List<Document> docs = documentRepository.findAllByDeletedFalse();
        if (docs.size() < 20) {
            throw new IllegalArgumentException("语料不足 20 条，无法评估");
        }

        double ratio = Math.max(0.1, Math.min(testRatio, 0.4));

        Map<String, List<Document>> byCategory = new LinkedHashMap<>();
        for (Document d : docs) {
            String c = d.getCategory() == null || d.getCategory().isBlank() ? "未分类" : d.getCategory();
            byCategory.computeIfAbsent(c, k -> new ArrayList<>()).add(d);
        }

        Random random = new Random(EVAL_SEED);
        List<Document> trainSet = new ArrayList<>();
        List<Document> testSet = new ArrayList<>();
        for (List<Document> list : byCategory.values()) {
            List<Document> shuffled = new ArrayList<>(list);
            java.util.Collections.shuffle(shuffled, random);
            int testCount = Math.max(1, (int) Math.round(shuffled.size() * ratio));
            if (shuffled.size() > 1) {
                testCount = Math.min(testCount, shuffled.size() - 1);
            }
            for (int i = 0; i < shuffled.size(); i++) {
                if (i < testCount) {
                    testSet.add(shuffled.get(i));
                } else {
                    trainSet.add(shuffled.get(i));
                }
            }
        }

        Model evalModel = buildModel(trainSet);

        Map<String, Map<String, Integer>> confusion = new LinkedHashMap<>();
        Set<String> allLabels = new HashSet<>(byCategory.keySet());
        for (String c : allLabels) {
            Map<String, Integer> row = new LinkedHashMap<>();
            for (String p : allLabels) {
                row.put(p, 0);
            }
            confusion.put(c, row);
        }

        int correct = 0;
        for (Document d : testSet) {
            String truth = d.getCategory() == null || d.getCategory().isBlank() ? "未分类" : d.getCategory();
            Map<String, Object> pred = predictWith(evalModel,
                    (d.getTitle() == null ? "" : d.getTitle()) + " " + (d.getContent() == null ? "" : d.getContent()), 1);
            String guess = String.valueOf(pred.get("label"));
            Map<String, Integer> row = confusion.computeIfAbsent(truth, k -> new LinkedHashMap<>());
            row.merge(guess, 1, Integer::sum);
            if (truth.equals(guess)) {
                correct++;
            }
        }

        List<Map<String, Object>> perClass = new ArrayList<>();
        double macroP = 0.0;
        double macroR = 0.0;
        double macroF1 = 0.0;
        int counted = 0;
        for (String c : allLabels) {
            Map<String, Integer> row = confusion.getOrDefault(c, Map.of());
            int tp = row.getOrDefault(c, 0);
            int truthCount = row.values().stream().mapToInt(Integer::intValue).sum();
            int predCount = 0;
            for (Map<String, Integer> r : confusion.values()) {
                predCount += r.getOrDefault(c, 0);
            }
            double precision = predCount == 0 ? 0 : (double) tp / predCount;
            double recall = truthCount == 0 ? 0 : (double) tp / truthCount;
            double f1 = (precision + recall) == 0 ? 0 : 2 * precision * recall / (precision + recall);

            Map<String, Object> rowOut = new LinkedHashMap<>();
            rowOut.put("category", c);
            rowOut.put("support", truthCount);
            rowOut.put("precision", Math.round(precision * 10000) / 10000.0);
            rowOut.put("recall", Math.round(recall * 10000) / 10000.0);
            rowOut.put("f1", Math.round(f1 * 10000) / 10000.0);
            perClass.add(rowOut);

            if (truthCount > 0) {
                macroP += precision;
                macroR += recall;
                macroF1 += f1;
                counted++;
            }
        }
        perClass.sort((a, b) -> Integer.compare((int) b.get("support"), (int) a.get("support")));

        Map<String, Object> accuracyRow = new LinkedHashMap<>();
        accuracyRow.put("accuracy", testSet.isEmpty() ? 0 : Math.round((double) correct / testSet.size() * 10000) / 10000.0);
        accuracyRow.put("macroPrecision", counted == 0 ? 0 : Math.round(macroP / counted * 10000) / 10000.0);
        accuracyRow.put("macroRecall", counted == 0 ? 0 : Math.round(macroR / counted * 10000) / 10000.0);
        accuracyRow.put("macroF1", counted == 0 ? 0 : Math.round(macroF1 / counted * 10000) / 10000.0);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("trainSize", trainSet.size());
        result.put("testSize", testSet.size());
        result.put("correct", correct);
        result.put("testRatio", ratio);
        result.put("metrics", accuracyRow);
        result.put("perClass", perClass);
        result.put("confusion", confusion);
        result.put("costMs", System.currentTimeMillis() - t0);
        return result;
    }

    /** 模型概况，供前端与报告展示 */
    public Map<String, Object> modelInfo() {
        Map<String, Object> m = new LinkedHashMap<>();
        Model mm = model;
        m.put("docTotal", mm == null ? 0 : mm.docTotal);
        m.put("vocabSize", mm == null ? 0 : mm.vocabSize);
        m.put("categories", mm == null ? 0 : mm.cats.size());
        m.put("trainedAt", mm == null ? null : mm.trainedAt);
        return m;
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
