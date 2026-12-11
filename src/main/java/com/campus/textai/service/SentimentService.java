package com.campus.textai.service;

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
 * 情感分析服务：情感词典 + 否定词 + 程度副词规则打分
 * <p>
 * 相比纯词典匹配，增加了两个语言现象处理：
 * 1. 否定翻转：情感词前 3 个词内出现否定词（不 / 没 / 未…）则极性取反
 * 2. 程度加权：情感词前出现程度副词（非常 / 极其 / 稍微…）按权重放大或缩小
 * 同时做句子级拆分，便于定位是哪一句在表达情绪。
 */
@Service
public class SentimentService {

    /** 正面情感词 */
    private static final Set<String> POSITIVE = new HashSet<>(Arrays.asList(
            "满意", "优秀", "开心", "高兴", "顺利", "成功", "方便", "高效", "热情", "完善",
            "提升", "支持", "赞", "好评", "推荐", "喜欢", "喜爱", "棒", "精彩", "丰富",
            "贴心", "周到", "及时", "清楚", "清晰", "合理", "公平", "公正", "专业", "认真",
            "负责", "耐心", "温暖", "舒适", "整洁", "美观", "先进", "创新", "实用", "有效",
            "收获", "进步", "成长", "感动", "惊喜", "欣慰", "放心", "安心", "省心", "便捷",
            "快速", "快速响应", "值得", "优质", "卓越", "出色", "完美", "理想", "积极", "乐观",
            "团结", "和谐", "友好", "融洽", "鼓舞", "振奋", "期待", "希望", "有信心", "给力",
            "性价比高", "物超所值", "受益匪浅", "赞不绝口", "井井有条", "有条不紊", "井然有序", "事半功倍"
    ));

    /** 负面情感词 */
    private static final Set<String> NEGATIVE = new HashSet<>(Arrays.asList(
            "失望", "糟糕", "麻烦", "拥堵", "失败", "延迟", "损坏", "投诉", "差", "遗憾",
            "困难", "崩溃", "生气", "愤怒", "不满", "抱怨", "吐槽", "讨厌", "恶心", "难受",
            "焦虑", "担心", "担忧", "害怕", "恐慌", "混乱", "杂乱", "脏", "吵", "挤",
            "慢", "卡顿", "卡", "断线", "掉线", "报错", "错误", "故障", "问题多", "不完善",
            "不合理", "不公平", "不公正", "不专业", "不负责", "不耐烦", "冷漠", "冷漠对待", "敷衍", "拖沓",
            "推诿", "扯皮", "浪费", "多余", "无效", "低效", "落后", "过时", "陈旧", "破旧",
            "贵", "太贵", "坑", "坑人", "忽悠", "欺骗", "虚假", "不实", "模糊", "含糊不清",
            "难以理解", "看不懂", "听不懂", "白跑一趟", "多次往返", "无人处理", "无人回应", "石沉大海", "遥遥无期", "得不偿失",
            "不稳定", "偏低", "跟不上", "不明显", "不足", "欠缺", "滞后", "拥挤", "嘈杂", "不便",
            "冷淡", "脏乱", "老旧", "涨价", "缺口", "难以满足", "有待改进", "有待提高", "亟需", "有问题"
    ));

    /** 程度副词及其权重 */
    private static final Map<String, Double> DEGREE = new HashMap<>();

    static {
        DEGREE.put("极其", 2.0);
        DEGREE.put("极为", 2.0);
        DEGREE.put("非常", 1.8);
        DEGREE.put("特别", 1.8);
        DEGREE.put("十分", 1.6);
        DEGREE.put("格外", 1.6);
        DEGREE.put("尤其", 1.5);
        DEGREE.put("相当", 1.5);
        DEGREE.put("比较", 1.2);
        DEGREE.put("较为", 1.2);
        DEGREE.put("稍微", 0.8);
        DEGREE.put("稍", 0.8);
        DEGREE.put("有点", 0.8);
        DEGREE.put("略", 0.7);
    }

    /** 否定词 */
    private static final Set<String> NEGATION = new HashSet<>(Arrays.asList(
            "不", "没", "没有", "无", "非", "未", "别", "莫", "勿", "毫无", "缺乏", "避免", "难以", "无法"
    ));

    /** 极性判定阈值：得分绝对值超过该值才算正/负向 */
    private static final double THRESHOLD = 1.0;

    private final SegmentService segmentService;
    private final HistoryService historyService;

    public SentimentService(SegmentService segmentService, HistoryService historyService) {
        this.segmentService = segmentService;
        this.historyService = historyService;
    }

    /**
     * 情感分析主入口：整篇打分 + 逐句打分 + 命中词溯源
     */
    public Map<String, Object> analyze(String text) {
        return analyze(text, true);
    }

    /** 报告内部抽样用：结果与 analyze 一致，但不写入情感分析历史表 */
    public Map<String, Object> analyzeSilent(String text) {
        return analyze(text, false);
    }

    private Map<String, Object> analyze(String text, boolean record) {
        long t0 = System.currentTimeMillis();

        Map<String, Object> docLevel = scoreOne(text);
        List<Map<String, Object>> sentences = new ArrayList<>();

        String[] parts = text.split("[。！？!?；;\\n]+");
        for (String s : parts) {
            String trimmed = s.trim();
            if (trimmed.length() < 2) {
                continue;
            }
            Map<String, Object> one = scoreOne(trimmed);
            if ((int) one.get("hitCount") == 0) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("sentence", trimmed);
            row.put("score", one.get("score"));
            row.put("polarity", one.get("polarity"));
            row.put("hits", one.get("hits"));
            sentences.add(row);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("text", text);
        result.put("score", docLevel.get("score"));
        result.put("polarity", docLevel.get("polarity"));
        result.put("hitCount", docLevel.get("hitCount"));
        result.put("positiveCount", docLevel.get("positiveCount"));
        result.put("negativeCount", docLevel.get("negativeCount"));
        result.put("hits", docLevel.get("hits"));
        result.put("sentences", sentences);
        result.put("costMs", System.currentTimeMillis() - t0);
        if (record) {
            historyService.recordSentiment(result);
        }
        return result;
    }

    /** 对单段文本打分，返回总分、极性、命中明细 */
    private Map<String, Object> scoreOne(String text) {
        List<String> words = segmentService.jiebaWords(text);
        double total = 0.0;
        int positive = 0;
        int negative = 0;
        List<Map<String, Object>> hits = new ArrayList<>();

        for (int i = 0; i < words.size(); i++) {
            String w = words.get(i);
            double polarity;
            if (POSITIVE.contains(w)) {
                polarity = 1.0;
            } else if (NEGATIVE.contains(w)) {
                polarity = -1.0;
            } else {
                continue;
            }

            // 向前回溯 3 个词，检查否定与程度修饰
            double degree = 1.0;
            boolean negated = false;
            for (int j = i - 1; j >= Math.max(0, i - 3); j--) {
                String prev = words.get(j);
                if (NEGATION.contains(prev)) {
                    negated = !negated;
                }
                if (DEGREE.containsKey(prev)) {
                    degree = Math.max(degree, DEGREE.get(prev));
                }
            }

            double finalScore = polarity * degree * (negated ? -1 : 1);
            total += finalScore;

            Map<String, Object> hit = new LinkedHashMap<>();
            hit.put("word", w);
            hit.put("polarity", finalScore > 0 ? "正向" : "负向");
            hit.put("degree", degree);
            hit.put("negated", negated);
            hit.put("contribution", Math.round(finalScore * 10000) / 10000.0);
            hit.put("index", i);
            hits.add(hit);

            if (finalScore > 0) {
                positive++;
            } else {
                negative++;
            }
        }

        String polarity = "中性";
        if (total >= THRESHOLD) {
            polarity = "正向";
        } else if (total <= -THRESHOLD) {
            polarity = "负向";
        }

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("score", Math.round(total * 10000) / 10000.0);
        m.put("polarity", polarity);
        m.put("hitCount", hits.size());
        m.put("positiveCount", positive);
        m.put("negativeCount", negative);
        m.put("hits", hits);
        return m;
    }
}
