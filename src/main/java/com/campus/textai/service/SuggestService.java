package com.campus.textai.service;

import com.campus.textai.nlp.llm.LlmClient;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 导入前的智能预填：根据正文推测主题分类、来源类型与标题。
 * <p>
 * 分类交给本地朴素贝叶斯模型；来源按关键词规则打分；标题优先由本地模型生成，
 * 模型没起或超时则退回规则式标题（"关于……的通知"结构或首句）。
 * 三个结果都只是建议值，导入前用户可以任意修改（下拉选择或直接打字）。
 */
@Service
public class SuggestService {

    /** "关于……的通知"这类公文标题结构，能直接截出来当标题用 */
    private static final Pattern NOTICE_TITLE =
            Pattern.compile("关于[^。！？\\n]{2,40}?(的通知|公告|通报|决定|办法|方案|安排|说明|细则|意见)");

    /** 句末标点，用来切第一句 */
    private static final Pattern SENTENCE_END = Pattern.compile("[。！？\\n]");

    /** 公文常见的开头称呼，做标题时要去掉 */
    private static final String[] PREFIXES = {
            "各学院：", "各二级学院：", "各部门：", "各位同学：",
            "全校各单位：", "各学院、各部门：", "亲爱的同学们："
    };

    /** 来源类型的判断线索：每组第一个是来源名，其余是关键词 */
    private static final String[][] SOURCE_HINTS = {
            {"通知公告", "通知", "公告", "通报", "现将", "特此", "报送", "截止", "逾期",
                    "受理", "各学院", "评审", "公示", "办理", "审批", "上报"},
            {"校园新闻", "记者", "报道", "举行", "召开", "开幕", "闭幕", "荣获", "获得",
                    "揭牌", "签约", "来访", "调研", "演出", "比赛", "颁奖", "仪式", "启动"},
            {"评论文本", "我觉得", "感觉", "吐槽", "太差", "难吃", "好吃", "不错", "满意",
                    "失望", "点赞", "推荐", "体验", "排队", "价格", "环境"},
            {"FAQ", "怎么", "如何", "是否", "能否", "可以吗", "请问", "哪里", "多少钱", "什么时候"}
    };

    private final ClassifyService classifyService;
    private final LlmClient llmClient;

    public SuggestService(ClassifyService classifyService, LlmClient llmClient) {
        this.classifyService = classifyService;
        this.llmClient = llmClient;
    }

    public Map<String, Object> suggest(String content) {
        long t0 = System.currentTimeMillis();
        String text = content == null ? "" : content.trim();

        // ---------- 1. 主题分类：本地朴素贝叶斯（静默，不写历史） ----------
        Map<String, Object> cls = classifyService.predictSilent(text, 3);
        String category = String.valueOf(cls.get("label"));

        // ---------- 2. 来源类型：关键词打分 ----------
        String source = guessSource(text);

        // ---------- 3. 标题：模型优先，规则兜底 ----------
        String title = titleByRule(text, category);
        String titleMethod = "规则提取";
        if (llmClient.available()) {
            try {
                String system = "你是校园文本编辑。请为给定的校园文本拟一个标题：12-22 个字，"
                        + "概括核心事件和对象，不使用书名号、引号和标点结尾，只输出标题本身，不要任何解释。";
                String user = text.length() > 1200 ? text.substring(0, 1200) : text;
                String cleaned = cleanTitle(llmClient.chat(system, user, 48, 0.3));
                if (cleaned.length() >= 6 && cleaned.length() <= 40) {
                    title = cleaned;
                    titleMethod = "本地模型";
                }
            } catch (Exception ignored) {
                // 模型未启动、超时或返回异常时保持规则标题，不影响导入流程
            }
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("title", title);
        data.put("titleMethod", titleMethod);
        data.put("category", category);
        data.put("categoryConfidence", cls.get("confidence"));
        data.put("categoryTop", cls.get("top"));
        data.put("source", source);
        data.put("costMs", System.currentTimeMillis() - t0);
        return data;
    }

    /**
     * 按关键词命中次数判断来源；命中太少就退回"手动录入"，不硬猜
     */
    private String guessSource(String text) {
        String best = "手动录入";
        int bestScore = 0;
        for (String[] group : SOURCE_HINTS) {
            int score = 0;
            for (int i = 1; i < group.length; i++) {
                score += countOccurrences(text, group[i]);
            }
            if (score > bestScore) {
                bestScore = score;
                best = group[0];
            }
        }
        // 疑问句式的短文本更容易是 FAQ
        if (bestScore < 2 && text.length() < 120 && (text.endsWith("？") || text.endsWith("?"))) {
            return "FAQ";
        }
        return bestScore >= 2 ? best : "手动录入";
    }

    private int countOccurrences(String text, String word) {
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(word, idx)) >= 0) {
            count++;
            idx += word.length();
        }
        return count;
    }

    /**
     * 规则式标题：优先截"关于……的通知"，否则取去掉称呼后的第一句
     */
    private String titleByRule(String text, String category) {
        Matcher m = NOTICE_TITLE.matcher(text);
        if (m.find()) {
            String s = m.group().trim();
            if (s.length() >= 6 && s.length() <= 40) {
                return s;
            }
        }
        String first = SENTENCE_END.split(text, 2)[0].trim();
        for (String p : PREFIXES) {
            if (first.startsWith(p)) {
                first = first.substring(p.length()).trim();
            }
        }
        if (first.isEmpty()) {
            first = text;
        }
        if (first.length() > 26) {
            first = first.substring(0, 26);
        }
        if (first.length() < 6) {
            first = first + "（" + category + "）";
        }
        return first;
    }

    /**
     * 清洗模型输出的标题：去掉"标题："前缀、各种引号书名号、结尾标点和换行
     */
    private String cleanTitle(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        s = s.replaceAll("^(标题|题目)\\s*[：:]\\s*", "");
        s = s.replaceAll("[《》“”\"'`]", "");
        s = s.replaceAll("[。！？!?；;，,、]+$", "");
        s = s.replaceAll("[\\r\\n]+", " ");
        return s.trim();
    }
}
