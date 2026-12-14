package com.campus.textai.业务层;

import com.campus.textai.自然语言处理.大模型.大模型客户端;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 校园公告生成服务
 * <p>
 * 用户给一句要求（提示词）+ 文种 / 语气 / 篇幅，本地 Qwen 写出整篇公告；
 * 生成结果按自然段拆开返回，前端把每一段做成独立可编辑块，
 * 用户可以对某一段单独提修改要求（只重写这一段），也可以直接手打改字。
 */
@Service
public class 内容创作服务 {

    /** 首段生成的角色设定：只写标题 + 一小段开头，不写整篇 */
    private static final String SYSTEM_PROMPT =
            "你是校园内容写作助手，能写校园通知、公告、通报、公示、温馨提示、新闻稿、公众号推文、活动文案和朋友圈文案。"
                    + "现在只需要写出开头：交代这件事是什么、面向谁、为什么做。"
                    + "写作要求：语言通顺、正式得体；只写用户提供的事实，"
                    + "用户没有提供的时间、地点、人名、联系人、电话、金额等信息一律不得编造，"
                    + "确有必要时写成“（具体时间待定）”“（联系人：请补充）”这类占位提示，占位提示只能嵌在相关句子里或放在句末，"
                    + "不许单独占一行、不许放在正文最前面；如果只是时间没说清楚，直接用“近期”“即将”这类模糊表述即可。"
                    + "标题写法：通知、公告、公示、通报类用“关于××的通知”这种公文式标题；"
                    + "新闻稿、推文、文案类用简洁有力的短标题。"
                    + "输出格式：第一行是标题，不超过 24 字，不要写“标题：”三个字；然后空一行；"
                    + "之后只写一个自然段，约 80-120 字；不要分段、不要小标题、不要写“特此通知”这类结尾套话；"
                    + "不要使用 Markdown 标记（#、*、-、>），不要用“1.”“-”这类列表符号，不要输出任何解释性文字。";

    /** 单段改写 */
    private static final String REWRITE_PROMPT =
            "你是高校行政办公室的公文编辑。用户会给你一段公文文字和一条修改要求，"
                    + "请只改写这一段，保留原有信息与公文语体，不要新增未提供的事实，不要输出解释、引号或前后缀说明，"
                    + "不得编造网址、电话、邮箱、联系人和具体日期，缺信息就保持原样或写占位提示，"
                    + "改写后每句话必须通顺完整，不要出现“的，这里都有…”这类残句，"
                    + "直接输出改写后的这一段文字。";

    /** 单段扩写；原文为空时按要求直接写一段新内容 */
    private static final String EXPAND_PROMPT =
            "你是校园内容写作助手。用户会给你一段文字和一条要求，请在保留原意和语体的前提下把它扩写得更充实："
                    + "补充背景、原因、具体做法、注意事项等细节，篇幅约为原文的 1.6-2 倍，但不要为了凑字数重复啰嗦。"
                    + "用户可能同时给出整篇的标题和已有内容，那只是用来对齐主题和前后衔接的参考，"
                    + "不要复述、不要重写其他段落，只输出需要扩写的这一段。"
                    + "严禁编造：网址、邮箱、联系电话、QQ群号、人名、具体日期和金额，用户没给就写“（详见群通知）”“（联系人：请补充）”这类占位提示，"
                    + "绝对不要自己造出 example.edu.cn 这种假网址或假电话号码。"
                    + "如果用户给的文字为空，就按用户的要求直接写一段新的内容，约 150-250 字，与上下文衔接。"
                    + "只输出正文，不要标题、不要解释、不要加引号、不要 Markdown 符号。";

    private final 大模型客户端 llmClient;
    private final 文本分类服务 classifyService;

    public 内容创作服务(大模型客户端 llmClient, 文本分类服务 classifyService) {
        this.llmClient = llmClient;
        this.classifyService = classifyService;
    }

    /**
     * 生成整篇公告
     *
     * @param prompt 用户的写作要求
     * @param type   文种：通知 / 公告 / 通报 / 公示 / 温馨提示
     * @param tone   语气：正式规范 / 简洁直接 / 亲切温和 / 严肃严厉
     * @param words  目标字数
     */
    public Map<String, Object> generate(String prompt, String type, String tone, int words) throws Exception {
        long t0 = System.currentTimeMillis();
        llmClient.ensureAvailable();

        String docType = normalizeType(type);
        String docTone = normalizeTone(tone);
        int target = words <= 0 ? 100 : Math.max(60, Math.min(200, words));

        StringBuilder user = new StringBuilder();
        user.append("文种：").append(docType).append("\n");
        user.append("语气：").append(docTone).append("\n");
        user.append("标题要求：").append(titleHint(docType)).append("\n");
        user.append("开头这一段：约 ").append(target).append(" 字\n");
        user.append("写作要求：").append(prompt.trim()).append("\n");
        user.append("请只写标题和开头的一个自然段，后面内容留给用户再逐步扩充。");

        int maxTokens = Math.min(500, target * 3 + 120);
        String raw = llmClient.chat(SYSTEM_PROMPT, user.toString(), maxTokens, 0.5);

        Map<String, String> parsed = parse(raw);
        String title = parsed.get("title");
        String body = trimLeadingPlaceholder(parsed.get("body"));

        // 模型偶尔只写一句话就收尾（十几个字），太干瘪，补一次让它写够
        if (body.replaceAll("\\s", "").length() < 70) {
            try {
                String raw2 = llmClient.chat(SYSTEM_PROMPT,
                        user + "\n补充要求：开头这一段要有 80-120 字，写 2-3 句话，把事项、"
                                + "面向对象和时间（或“近期”这类模糊说法）交代清楚，不要只写一句话就结束。",
                        maxTokens, 0.65);
                Map<String, String> p2 = parse(raw2);
                String body2 = trimLeadingPlaceholder(p2.get("body"));
                if (body2.length() > body.length()) {
                    body = body2;
                    if (p2.get("title") != null && !p2.get("title").isBlank()) {
                        title = p2.get("title");
                    }
                }
            } catch (Exception ignored) {
                // 补写失败就用第一次的结果
            }
        }
        List<String> paragraphs = splitParagraphs(body);

        // 模型有时直接把文种当成标题（“温馨提示”“通知”），这里兜一层
        title = fitTitle(title, body, docType);

        // 分类建议：导入语料库时直接沿用，用户也可以改；置信度太低就不硬给，避免误导
        String category = "未分类";
        double categoryConfidence = 0;
        try {
            Map<String, Object> cls = classifyService.predictSilent(title + " " + body, 1);
            Object label = cls.get("label");
            Object conf = cls.get("confidence");
            if (label != null && conf instanceof Number) {
                categoryConfidence = ((Number) conf).doubleValue();
                if (categoryConfidence >= 0.45) {
                    category = String.valueOf(label);
                }
            }
        } catch (Exception ignored) {
            // 分类只作建议，失败不影响主流程
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("title", title);
        data.put("paragraphs", paragraphs);
        data.put("body", String.join("\n\n", paragraphs));
        data.put("wordCount", body.replaceAll("\\s", "").length());
        data.put("category", category);
        data.put("categoryConfidence", Math.round(categoryConfidence * 10000) / 100.0);
        data.put("type", docType);
        data.put("generateMs", System.currentTimeMillis() - t0);
        return data;
    }

    /**
     * 只改写其中一段：输入原文 + 该段的修改要求 + 整篇背景
     */
    public Map<String, Object> rewrite(String text, String instruction, String type,
                                       String title, String context) throws Exception {
        long t0 = System.currentTimeMillis();
        llmClient.ensureAvailable();

        String docType = normalizeType(type);
        String src = text.trim();
        // 单段改写输入很短，超长文本先截断，避免无意义的长推理
        if (src.length() > 1500) {
            src = src.substring(0, 1500);
        }

        String user = "这是一篇校园" + docType + "中的一段。\n"
                + contextBlock(title, context)
                + "需要改写的这一段：\n\"\"\"\n" + src + "\n\"\"\"\n"
                + "修改要求：" + instruction.trim() + "\n"
                + "请只输出改写后的这一段，字数与原文接近，主题必须与整篇保持一致。";

        int maxTokens = Math.min(900, src.length() * 2 + 200);
        String raw = llmClient.chat(REWRITE_PROMPT, user, maxTokens, 0.4);
        String cleaned = cleanParagraph(raw);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("text", cleaned);
        data.put("wordCount", cleaned.replaceAll("\\s", "").length());
        data.put("costMs", System.currentTimeMillis() - t0);
        return data;
    }

    /**
     * 把其中一段扩写得更充实；原文为空时按用户要求新写一段
     *
     * @param text        原段落，可为空
     * @param instruction 扩写方向，可为空（默认在原意基础上补充细节）
     */
    public Map<String, Object> expand(String text, String instruction, String type,
                                      String title, String context) throws Exception {
        long t0 = System.currentTimeMillis();
        llmClient.ensureAvailable();

        String docType = normalizeType(type);
        String src = text == null ? "" : text.trim();
        if (src.length() > 1500) {
            src = src.substring(0, 1500);
        }
        String ins = (instruction == null || instruction.isBlank())
                ? "在原意基础上补充背景、具体安排与注意事项，写得更完整一些"
                : instruction.trim();

        StringBuilder user = new StringBuilder();
        user.append("内容类型：").append(docType).append("\n");
        user.append(contextBlock(title, context));
        if (!src.isEmpty()) {
            user.append("需要扩写的这一段：\n\"\"\"\n").append(src).append("\n\"\"\"\n");
            user.append("扩写时保持这一段在整篇里的作用不变，主题不能跑偏。\n");
        } else {
            user.append("这一段目前是空的，请按要求直接写一段新的内容。\n");
            user.append("注意：上面只列了已有各段的开头，你要写的是紧接其后的一段，"
                    + "不能重复、复述已有段落里的句子，也不能把已有内容再讲一遍。\n");
        }
        int srcLen = src.replaceAll("\\s", "").length();
        int 下限;
        int 上限;
        if (srcLen == 0) {
            下限 = 150;
            上限 = 250;
        } else if (srcLen < 120) {
            // 短段落：至少多写一半，否则模型只会换几个词，字数原地打转
            下限 = srcLen + 60;
            上限 = Math.min(600, Math.max(下限 + 60, (int) Math.round(srcLen * 2.0)));
        } else {
            下限 = (int) Math.round(srcLen * 1.25);
            上限 = Math.min(600, Math.max(下限 + 60, (int) Math.round(srcLen * 1.8)));
        }
        user.append("要求：").append(ins).append("\n");
        user.append("现在这一段是 ").append(srcLen).append(" 字，扩写后必须写到 ")
                .append(下限).append("-").append(上限).append(" 字。");
        if (srcLen > 0) {
            user.append("扩写规则：原文每一句都要保留，只在句子之间补充背景、细节、具体安排和注意事项；")
                    .append("禁止删句、禁止把原句压缩重写、禁止只换几个词，字数必须比原文明显变多。");
        }

        int maxTokens = Math.min(1200, 上限 * 2 + 120);
        String raw = llmClient.chat(EXPAND_PROMPT, user.toString(), maxTokens, 0.55);
        String cleaned = clampLength(trimLeadingPlaceholder(cleanParagraph(raw)),
                (int) Math.round(上限 * 1.15));

        // 模型偶尔偷懒：长度没长进甚至变短，带更硬的要求再要一次
        if (srcLen > 0 && 字数(cleaned) <= srcLen + 10) {
            try {
                String 追写 = llmClient.chat(EXPAND_PROMPT,
                        user + "\n上一次只写了 " + 字数(cleaned) + " 字，没有达到要求。"
                                + "这次必须写到 " + 下限 + " 字以上，保留原文所有句子，只做补充，不要重写。",
                        maxTokens, 0.6);
                String 第二稿 = clampLength(trimLeadingPlaceholder(cleanParagraph(追写)),
                        (int) Math.round(上限 * 1.15));
                if (字数(第二稿) > 字数(cleaned)) {
                    cleaned = 第二稿;
                }
            } catch (Exception ignored) {
                // 追写失败就用第一次的结果
            }
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("text", cleaned);
        data.put("wordCount", 字数(cleaned));
        data.put("originWordCount", srcLen);
        data.put("minWords", 下限);
        data.put("maxWords", 上限);
        data.put("costMs", System.currentTimeMillis() - t0);
        return data;
    }

    /**
     * 标题兜底：模型只写了文种（如“温馨提示”“通知”）或写得过短时，
     * 用正文首句提炼出“关于××的<文种>”。
     */
    private String fitTitle(String title, String body, String docType) {
        String t = title == null ? "" : title.trim();
        String bare = t.replaceAll("[\\s，。！？、：；“”\"'（）()]", "");
        if (bare.length() >= 6 && !bare.equals(docType)) {
            return t;
        }
        String key = firstSentence(body)
                .replaceAll("^[为了随着近期日前当前目前我们我]+", "")
                .replaceAll("[，,。；;！!].*$", "")
                .replaceAll("\\s", "");
        // 避免出现“关于通报…的通报”这种重复
        key = key.replaceFirst("^" + docType, "");
        if (key.length() > 12) {
            key = key.substring(0, 12);
        }
        if (key.length() >= 4) {
            return "关于" + key + "的" + docType;
        }
        return t.isEmpty() ? docType : t;
    }

    /**
     * 按文种给出标题写法，避免推文、文案被写成公文标题
     */
    private String titleHint(String docType) {
        switch (docType) {
            case "通知":
            case "公告":
                return "公文式，用“关于××的通知（公告）”，要写清事项";
            case "通报":
            case "公示":
                return "公文式，用“关于××的通报（公示）”，要写清对象和事项";
            case "温馨提示":
                return "用一句话点明提醒什么事，例如“宿舍用电安全请同学们注意”，绝不要只写“温馨提示”四个字";
            case "新闻稿":
                return "新闻标题式，突出主体和事件，例如“我校举办××活动”";
            case "公众号推文":
                return "活泼有吸引力，可用短句或悬念，绝不要写成“关于…的通知”";
            case "活动文案":
                return "有号召力，突出活动亮点和参与感";
            case "朋友圈文案":
                return "口语化、第一人称、短，可带情绪";
            default:
                return "简洁点明主题，不超过 30 字";
        }
    }

    /**
     * 去掉正文开头的括号占位。
     * 模型很容易在开头先写一句“（具体时间待定）”，读起来很生硬，
     * 这里直接删掉这个占位和紧跟的逗号，让首句直接进入正题。
     */
    private String trimLeadingPlaceholder(String body) {
        if (body == null) {
            return "";
        }
        String s = body.trim();
        // 允许首行是单独的占位行，或首句以占位开头
        s = s.replaceFirst("^[\\(（][^\\)）]{0,24}[\\)）]\\s*[，,、]?\\s*\\n?", "");
        return s.trim();
    }

    /**
     * 按句子边界把文字收到 max 字以内；不足或刚好则原样返回，避免半句截断
     */
    /** 去空白后的字数：全服务统一口径，避免前后端算出来差一个字 */
    private int 字数(String s) {
        return s == null ? 0 : s.replaceAll("\\s", "").length();
    }

    private String clampLength(String text, int max) {        if (text == null || text.isEmpty()) {
            return text;
        }
        String flat = text.replaceAll("\\s", "");
        if (flat.length() <= max) {
            return text;
        }
        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (String seg : text.split("(?<=[。！？；])")) {
            int len = seg.replaceAll("\\s", "").length();
            if (count > 0 && count + len > max) {
                break;
            }
            sb.append(seg);
            count += len;
        }
        String out = sb.toString().trim();
        // 极端情况（一句就超长）保留原文，不返回空串
        return out.isEmpty() ? text : out;
    }

    /**
     * 拼整篇背景块：标题 + 已有各段开头摘要，供单段改写 / 扩写时对齐主题，避免越改越跑偏。
     * 只给摘要不给全文，否则模型容易直接抄已有段落。
     */
    private String contextBlock(String title, String context) {
        StringBuilder sb = new StringBuilder();
        String t = title == null ? "" : title.trim();
        String c = context == null ? "" : context.trim();
        if (!t.isEmpty()) {
            sb.append("整篇标题：").append(t).append("\n");
        }
        if (!c.isEmpty()) {
            List<String> paras = splitParagraphs(c);
            if (paras.size() > 8) {
                paras = paras.subList(0, 8);
            }
            sb.append("整篇已有段落（只列每段开头，用于对齐主题，禁止复述）：\n");
            for (int i = 0; i < paras.size(); i++) {
                String p = paras.get(i);
                if (p.length() > 18) {
                    p = p.substring(0, 18) + "…";
                }
                sb.append(i + 1).append(". ").append(p).append("\n");
            }
        }
        return sb.toString();
    }

    // ---------------- 内部工具 ----------------

    /** 支持的文种；不在白名单里的按“通知”处理，避免把任意文本塞进提示词 */
    private static final java.util.Set<String> TYPES = java.util.Set.of(
            "通知", "公告", "通报", "公示", "温馨提示", "新闻稿", "公众号推文", "活动文案", "朋友圈文案");

    private String normalizeType(String type) {
        if (type == null || type.isBlank()) {
            return "通知";
        }
        String t = type.trim();
        return TYPES.contains(t) ? t : "通知";
    }

    private String normalizeTone(String tone) {
        if (tone == null || tone.isBlank()) {
            return "正式规范";
        }
        String t = tone.trim();
        return switch (t) {
            case "简洁直接", "亲切温和", "严肃严厉", "正式规范" -> t;
            default -> "正式规范";
        };
    }

    /**
     * 把模型输出拆成标题 + 正文：第一行当标题，其余作正文
     */
    private Map<String, String> parse(String raw) {
        String s = raw == null ? "" : raw.trim().replace("\r\n", "\n").replace("\r", "\n");
        s = s.replaceAll("^```[a-zA-Z]*\\s*", "").replaceAll("```\\s*$", "");
        s = s.replaceAll("^(标题|题目)\\s*[：:]\\s*", "");
        s = s.replaceAll("[\\u3000]+", " ");

        String title = "";
        String body = s;
        int idx = s.indexOf('\n');
        if (idx > 0) {
            String first = s.substring(0, idx).trim();
            String rest = s.substring(idx + 1).trim();
            // 第一行足够短才当标题，否则说明模型没分行，整段都当正文
            if (!first.isEmpty() && first.length() <= 40 && !rest.isEmpty()) {
                title = stripMarkdown(first);
                body = rest;
            }
        }
        if (title.isEmpty()) {
            title = firstSentence(s);
        }
        body = stripMarkdown(body).trim();
        return Map.of("title", title, "body", body);
    }

    /**
     * 正文拆段：优先按空行拆；模型若每段只用一个换行，退化为按单个换行拆
     */
    private List<String> splitParagraphs(String body) {
        List<String> list = new ArrayList<>();
        if (body == null || body.isBlank()) {
            return list;
        }
        String[] blocks = body.split("\n{2,}");
        if (blocks.length <= 1 && body.contains("\n")) {
            blocks = body.split("\n+");
        }
        for (String b : blocks) {
            String p = cleanParagraph(b);
            if (!p.isEmpty()) {
                list.add(p);
            }
        }
        if (list.isEmpty()) {
            list.add(cleanParagraph(body));
        }
        return list;
    }

    /**
     * 清理单段文字：去掉 Markdown 符号、列表符号与首尾引号
     */
    private String cleanParagraph(String s) {
        if (s == null) {
            return "";
        }
        String p = stripMarkdown(s.trim());
        p = p.replaceAll("^[\"“”『』]+", "").replaceAll("[\"“”『』]+$", "");
        return p.trim();
    }

    private String stripMarkdown(String s) {
        String r = s.replace("\r", "");
        // 行首标题符号、项目符号
        r = r.replaceAll("(?m)^\\s*#{1,6}\\s*", "");
        r = r.replaceAll("(?m)^\\s*[\\*\\-•·]\\s+", "");
        // 行首纯阿拉伯序号（1. 2、 3)），保留“一、二、”这类公文序号
        r = r.replaceAll("(?m)^\\s*\\d+\\s*[.、)）]\\s*", "");
        // 成对强调符号
        r = r.replace("**", "").replace("__", "").replace("`", "");
        return r;
    }

    private String firstSentence(String s) {
        String t = stripMarkdown(s).trim();
        int cut = t.length();
        for (String sep : new String[]{"。", "！", "？", "\n"}) {
            int i = t.indexOf(sep);
            if (i > 0 && i < cut) {
                cut = i;
            }
        }
        String first = t.substring(0, cut).trim();
        if (first.length() > 30) {
            first = first.substring(0, 30);
        }
        return first.isEmpty() ? "校园公告" : first;
    }
}