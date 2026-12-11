package com.campus.textai.service;

import com.hankcs.hanlp.HanLP;
import com.hankcs.hanlp.seg.common.Term;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 命名实体识别服务：HanLP 词性标注 + 校园领域规则词典
 * <p>
 * 两路识别结果按字符位置合并去重：
 * - 规则路：日期、时间、金额、电话、邮箱、学号、网址（正则，精度高）
 * - 词性路：人名 / 地名 / 机构名 / 专有名词（HanLP 词性体系）
 */
@Service
public class NerService {

    private final HistoryService historyService;

    public NerService(HistoryService historyService) {
        this.historyService = historyService;
    }

    /** HanLP 词性前缀 -> 实体类型 */
    private static final Map<String, String> NATURE_TYPE = new LinkedHashMap<>();

    static {
        NATURE_TYPE.put("nr", "人名");
        NATURE_TYPE.put("ns", "地名");
        NATURE_TYPE.put("nt", "机构名");
        NATURE_TYPE.put("nz", "专有名词");
        NATURE_TYPE.put("t", "时间");
    }

    /** 校园领域机构词表：HanLP 未必识别为 nt，用词典兜底 */
    private static final List<String> ORG_WORDS = List.of(
            "教务处", "学生处", "学生工作处", "学生工作部", "研究生院", "研究生工作部", "图书馆",
            "后勤处", "保卫处", "财务处", "招生办", "招生就业处", "就业指导中心", "心理健康中心",
            "信息中心", "信息与网络中心", "校团委", "团委", "学生会", "党委", "党委宣传部", "校长办公室",
            "计算机学院", "人工智能学院", "智能科学与技术学院", "经济学院", "管理学院", "外国语学院",
            "大数据学院", "软件学院", "马克思主义学院", "体育部", "实验中心", "宿管中心", "校医院",
            "资产管理处", "国际合作处", "学科建设办公室", "校园服务中心"
    );

    /** 规则实体定义：类型名 + 正则 */
    private static final List<Rule> RULES = List.of(
            new Rule("日期", Pattern.compile("(\\d{4}年)?\\d{1,2}月\\d{1,2}(日|号)")),
            new Rule("日期", Pattern.compile("星期[一二三四五六日天]")),
            new Rule("时间", Pattern.compile("[上下]午\\d{1,2}(点|时)(\\d{1,2}分)?")),
            new Rule("时间", Pattern.compile("\\d{1,2}:\\d{2}")),
            new Rule("金额", Pattern.compile("\\d+(.\\d+)?(万元|元|块)")),
            new Rule("联系方式", Pattern.compile("1[3-9]\\d{9}")),
            new Rule("联系方式", Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.(com|cn|edu\\.cn|net)")),
            new Rule("学号", Pattern.compile("\\d{10}"))
    );

    /**
     * 常见单字姓氏：单字人名合并必须以前一字为姓氏为前提，
     * 否则会把"须于"“由张”这类虚词拼接成假人名
     */
    private static final Set<String> SURNAMES = Set.of(
            "王", "李", "张", "刘", "陈", "杨", "黄", "赵", "吴", "周", "徐", "孙", "马", "朱", "胡", "郭",
            "何", "高", "林", "罗", "郑", "梁", "谢", "宋", "唐", "许", "韩", "冯", "邓", "曹", "彭", "曾",
            "肖", "田", "董", "袁", "潘", "于", "蒋", "蔡", "余", "杜", "叶", "程", "苏", "魏", "吕", "丁",
            "任", "沈", "姚", "卢", "姜", "崔", "钟", "谭", "陆", "汪", "范", "金", "石", "廖", "贾", "夏",
            "韦", "方", "白", "邹", "孟", "熊", "秦", "邱", "江", "尹", "薛", "段", "雷", "侯", "龙", "史",
            "陶", "黎", "贺", "顾", "毛", "郝", "龚", "邵", "万", "钱", "严", "武", "戴", "莫", "孔", "向",
            "汤", "常", "温", "康", "施", "文", "牛", "樊", "葛", "邢", "安", "齐", "易", "乔", "伍", "庞",
            "颜", "倪", "庄", "聂", "章", "鲁", "岳", "翟", "殷", "詹", "申", "欧", "耿", "关", "兰", "焦"
    );

    private record Rule(String type, Pattern pattern) {
    }

    /**
     * 识别人名、地名、机构名、时间、金额等实体
     */
    public Map<String, Object> recognize(String text) {
        long t0 = System.currentTimeMillis();
        List<Map<String, Object>> entities = new ArrayList<>();
        Map<String, Integer> counter = new LinkedHashMap<>();

        // ---------- 规则路 ----------
        for (Rule r : RULES) {
            Matcher m = r.pattern().matcher(text);
            while (m.find()) {
                addEntity(entities, counter, m.group(), r.type(), m.start(), m.end(), "规则");
            }
        }

        // ---------- 机构词典扫描路 ----------
        // 直接扫原文而不是逐个分词结果，避免 HanLP 把"学生工作处"切成"学生/工作处"后词典失效
        for (String org : ORG_WORDS) {
            int from = 0;
            while (true) {
                int idx = text.indexOf(org, from);
                if (idx < 0) {
                    break;
                }
                addEntity(entities, counter, org, "机构名", idx, idx + org.length(), "词典");
                from = idx + org.length();
            }
        }

        // ---------- 词性路 ----------
        try {
            List<Term> terms = HanLP.segment(text);
            int cursor = 0;
            Term prev = null;
            int prevStart = -1;
            for (Term t : terms) {
                String word = t.word;
                String nature = t.nature == null ? "" : t.nature.toString();
                int start = text.indexOf(word, cursor);
                if (start < 0) {
                    start = cursor;
                }
                cursor = start + word.length();

                // 单字人名合并：HanLP 常把"张伟"切成 张/q + 伟/nr，两字合起来才是完整姓名
                if (word.length() == 1 && nature.startsWith("nr")
                        && prev != null && prev.word.length() == 1 && prevStart >= 0
                        && SURNAMES.contains(prev.word)) {
                    addEntity(entities, counter, prev.word + word, "人名", prevStart, cursor, "HanLP");
                    prev = null;
                    prevStart = -1;
                    continue;
                }

                String type = matchType(nature);
                if (type != null && word.length() >= 2) {
                    // 人名再加一道形态校验：HanLP 会把"须于"这类虚词标成 nr，只有姓氏开头才算姓名
                    // 时间再加一道过滤："日前"这类由日期切出来的碎片不算时间实体
                    boolean fakeTime = "时间".equals(type) && NON_TIME_WORDS.contains(word);
                    if (!fakeTime && (!"人名".equals(type) || looksLikePersonName(word))) {
                        addEntity(entities, counter, word, type, start, cursor, "HanLP");
                    }
                }
                prev = t;
                prevStart = start;
            }
        } catch (Exception e) {
            // HanLP 数据缺失时降级为纯规则识别，接口不中断
        }

        // 按出现位置排序
        entities.sort((a, b) -> Integer.compare((int) a.get("start"), (int) b.get("start")));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("text", text);
        result.put("entities", entities);
        result.put("total", entities.size());
        result.put("summary", counter);
        result.put("costMs", System.currentTimeMillis() - t0);
        historyService.recordNer(result);
        return result;
    }

    /** 复姓表，配合常见单姓做人名形态校验 */
    private static final List<String> COMPOUND_SURNAMES = List.of(
            "欧阳", "司马", "上官", "诸葛", "东方", "皇甫", "尉迟", "公孙",
            "慕容", "长孙", "宇文", "司徒", "令狐", "夏侯", "南宫", "端木"
    );

    /**
     * HanLP 会把“日前”“日内”“日后”这类由“日 + 方位字”拼出来的片段标成时间词 t，
     * 而前半截已被规则路识别为日期，这里直接跳过，避免出现“日前”这种假时间实体。
     */
    private static final Set<String> NON_TIME_WORDS = Set.of(
            "日前", "日内", "日后", "日起", "日止", "日当天"
    );

    /**
     * 人名形态校验：中文姓名首字必须落在常见姓氏表或复姓表内。
     * HanLP 存在把"须于"等虚词标注为 nr 的情况，靠这一步过滤掉假人名。
     */
    private boolean looksLikePersonName(String word) {
        if (word == null || word.length() < 2) {
            return false;
        }
        if (SURNAMES.contains(word.substring(0, 1))) {
            return true;
        }
        for (String compound : COMPOUND_SURNAMES) {
            if (word.startsWith(compound)) {
                return true;
            }
        }
        return false;
    }

    /** 词性前缀匹配：nrfg / nr1 / ns2 等都归入父类 */
    private String matchType(String nature) {        if (nature == null || nature.isEmpty()) {
            return null;
        }
        for (Map.Entry<String, String> e : NATURE_TYPE.entrySet()) {
            if (nature.startsWith(e.getKey())) {
                return e.getValue();
            }
        }
        return null;
    }

    /** 按位置去重后加入结果；同一位置已有实体则跳过（规则优先） */
    private void addEntity(List<Map<String, Object>> list, Map<String, Integer> counter,
                           String text, String type, int start, int end, String engine) {
        for (Map<String, Object> exist : list) {
            int s = (int) exist.get("start");
            int e = (int) exist.get("end");
            if (s == start) {
                return;
            }
            if (start >= s && end <= e) {
                return;
            }
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("text", text);
        m.put("type", type);
        m.put("start", start);
        m.put("end", end);
        m.put("engine", engine);
        list.add(m);
        counter.merge(type, 1, Integer::sum);
    }

    /** 实体类型统计，供前端图例展示 */
    public Map<String, Integer> typeStat() {
        Map<String, Integer> m = new HashMap<>();
        m.put("人名", 0);
        m.put("地名", 0);
        m.put("机构名", 0);
        m.put("日期", 0);
        m.put("金额", 0);
        return m;
    }
}
