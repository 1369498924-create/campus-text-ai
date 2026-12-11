package com.campus.textai.service;

import com.hankcs.hanlp.HanLP;
import com.hankcs.hanlp.seg.common.Term;
import com.huaban.analysis.jieba.JiebaSegmenter;
import com.huaban.analysis.jieba.JiebaSegmenter.SegMode;
import com.huaban.analysis.jieba.SegToken;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 中文分词与词法分析服务：jieba 与 HanLP 双引擎
 * - jieba：零外部数据依赖，作为默认引擎
 * - HanLP：带词性标注，作为对照引擎（需 data 包，异常时降级）
 */
@Service
public class SegmentService {

    private static final Logger log = LoggerFactory.getLogger(SegmentService.class);

    private final JiebaSegmenter jieba = new JiebaSegmenter();

    /** jieba 分词，返回词列表 */
    public List<String> jiebaWords(String text) {
        List<SegToken> tokens = jieba.process(text, SegMode.SEARCH);
        List<String> words = new ArrayList<>();
        for (SegToken t : tokens) {
            String w = t.word == null ? "" : t.word.trim();
            if (!w.isEmpty()) {
                words.add(w);
            }
        }
        return words;
    }

    /** jieba 分词并拼成空格分隔串，供 Lucene 索引使用 */
    public String segToString(String text) {
        return String.join(" ", jiebaWords(text));
    }

    /** HanLP 分词 + 词性标注；异常时返回空列表，保证接口不崩 */
    public List<Map<String, String>> hanlpWords(String text) {
        List<Map<String, String>> list = new ArrayList<>();
        try {
            List<Term> terms = HanLP.segment(text);
            for (Term t : terms) {
                Map<String, String> m = new LinkedHashMap<>();
                m.put("word", t.word);
                m.put("nature", t.nature == null ? "" : t.nature.toString());
                list.add(m);
            }
        } catch (Exception e) {
            log.warn("HanLP 分词失败，已降级：{}", e.getMessage());
        }
        return list;
    }

    /** 双引擎对照结果 */
    public Map<String, Object> compare(String text) {
        Map<String, Object> result = new LinkedHashMap<>();
        long t0 = System.currentTimeMillis();
        List<String> jiebaList = jiebaWords(text);
        long jiebaMs = System.currentTimeMillis() - t0;

        long t1 = System.currentTimeMillis();
        List<Map<String, String>> hanlpList = hanlpWords(text);
        long hanlpMs = System.currentTimeMillis() - t1;

        result.put("text", text);
        result.put("jieba", jiebaList);
        result.put("jiebaCount", jiebaList.size());
        result.put("jiebaMs", jiebaMs);
        result.put("hanlp", hanlpList);
        result.put("hanlpCount", hanlpList.size());
        result.put("hanlpMs", hanlpMs);
        return result;
    }
}
