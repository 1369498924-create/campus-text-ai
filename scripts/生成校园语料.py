# -*- coding: utf-8 -*-
"""
校园模拟语料生成与导入脚本
生成四类文本（通知公告 / 校园新闻 / 评论文本 / FAQ），通过 API 灌入系统
用法：python build_corpus.py [数量]
"""
import json
import random
import sys
import time
import urllib.error
import urllib.request

API = "http://127.0.0.1:8080/api/corpus/import"

random.seed(20261201)

DEPTS = ["教务处", "学生工作处", "后勤保障中心", "图书馆", "团委", "信息中心", "招生就业处", "保卫处"]
PLACES = ["学术报告厅", "学生活动中心", "图书馆三楼", "体育馆", "教学楼A栋", "第二食堂", "创新创业中心"]
DATES = ["12月15日", "12月20日", "1月5日", "本周五", "下周一", "12月25日", "1月10日"]
TIMES = ["上午9:00", "下午14:30", "晚上19:00", "中午12:30", "上午10:00"]
MAJORS = ["智能科学与技术", "大数据管理与应用", "计算机科学与技术", "软件工程", "人工智能", "数据科学与大数据技术"]
SCHOOLS = ["重庆财经学院", "信息工程学院", "人工智能学院", "管理学院", "会计学院"]


def notice():
    kind = random.choice([
        "国家奖学金", "国家励志奖学金", "助学金", "优秀学生干部评选", "三好学生评选", "学业奖学金"
    ])
    dept = random.choice(DEPTS)
    date = random.choice(DATES)
    title = f"关于开展2026年度{kind}评审工作的通知"
    content = (
        f"各学院：根据上级有关文件精神，现启动2026年度{kind}评审工作。"
        f"申请条件为全日制在校学生，学习成绩优良，无违纪记录。"
        f"申请材料包括学习成绩单、获奖证书复印件、个人陈述一份、家庭情况说明。"
        f"请各学院于{date}前将推荐名单及相关材料报送{dept}，逾期不再受理。"
        f"评审坚持公开、公平、公正原则，严禁弄虚作假，一经查实取消资格。"
        f"咨询电话：023-8888{random.randint(1000, 9999)}。"
    )
    return title, content, "奖助学金", "通知公告"


def course_notice():
    dept = random.choice(DEPTS)
    date = random.choice(DATES)
    course = random.choice(["大学英语", "线性代数", "数据结构", "机器学习", "自然语言处理", "操作系统", "计算机网络"])
    title = f"关于2026-2027学年第一学期{course}课程安排调整的通知"
    content = (
        f"各位同学：因教学计划调整，{course}课程的上课时间由原来的{random.choice(TIMES)}"
        f"调整为{random.choice(TIMES)}，上课地点调整为{random.choice(PLACES)}。"
        f"请同学们相互转告，按时到课。如有疑问请联系{dept}，"
        f"调整自{date}起执行。"
    )
    return title, content, "教学安排", "通知公告"


def exam_notice():
    dept = random.choice(DEPTS)
    date = random.choice(DATES)
    subject = random.choice(["高等数学", "大学物理", "程序设计基础", "概率论与数理统计", "数据库原理"])
    title = f"关于{subject}期末考试安排的通知"
    content = (
        f"各位同学：{subject}期末考试定于{date}{random.choice(TIMES)}在{random.choice(PLACES)}举行。"
        f"考试形式为闭卷，时长120分钟。请携带学生证和身份证入场，"
        f"严禁携带手机等电子设备。考场安排详见{dept}公告栏。"
        f"如有特殊情况需申请缓考，请提前三个工作日提交书面申请。"
    )
    return title, content, "考试安排", "通知公告"


def life_notice():
    dept = random.choice(["后勤保障中心", "保卫处", "信息中心"])
    date = random.choice(DATES)
    kind = random.choice(["停电", "停水", "网络维护", "消防演练", "宿舍安全检查"])
    title = f"关于{date}{kind}的通知"
    content = (
        f"各位师生：因设备检修需要，{date}{random.choice(TIMES)}起对{random.choice(PLACES)}"
        f"及周边区域进行{kind}，预计持续{random.randint(2, 6)}小时。"
        f"请提前做好准备，妥善安排学习生活。给您带来不便，敬请谅解。"
        f"如有紧急情况请联系{dept}值班电话。"
    )
    return title, content, "校园生活", "通知公告"


def news():
    dept = random.choice(SCHOOLS)
    place = random.choice(PLACES)
    date = random.choice(DATES)
    event = random.choice([
        "人工智能创新大赛", "程序设计竞赛", "创新创业训练营", "学术论坛", "志愿服务月",
        "校园马拉松", "辩论赛", "职业生涯规划大赛", "网络安全宣传周", "读书分享会"
    ])
    title = f"{dept}成功举办{event}"
    content = (
        f"{date}，由{dept}主办的{event}在{place}顺利举行。本次活动共有来自各学院的"
        f"{random.randint(80, 600)}名师生参与。活动分为主题报告、分组实践和成果展示三个环节，"
        f"邀请了多位行业专家现场点评。参赛团队围绕真实业务场景提出解决方案，"
        f"展现了扎实的专业能力和良好的团队协作精神。最终评选出一等奖{random.randint(1, 3)}项、"
        f"二等奖{random.randint(2, 6)}项。本次活动有效提升了学生的实践能力与创新意识。"
    )
    return title, content, "校园新闻", "校园新闻"


def lecture():
    dept = random.choice(DEPTS)
    place = random.choice(PLACES)
    date = random.choice(DATES)
    speaker = random.choice(["李教授", "王研究员", "张博士", "陈老师", "刘工程师"])
    topic = random.choice([
        "大模型时代的自然语言处理", "知识图谱构建与应用", "多模态学习前沿进展",
        "智能问答系统设计", "文本挖掘与舆情分析", "预训练模型微调实践"
    ])
    title = f"学术讲座：{topic}"
    content = (
        f"{dept}将于{date}{random.choice(TIMES)}在{place}举办学术讲座，"
        f"主题为“{topic}”，主讲人为{speaker}。讲座将围绕该领域的关键技术、"
        f"典型应用案例和未来发展趋势展开，并设置现场交流环节。"
        f"欢迎{random.choice(MAJORS)}等相关专业师生参加，无需报名，座位有限先到先得。"
    )
    return title, content, "学术讲座", "校园新闻"


def job_fair():
    dept = "招生就业处"
    date = random.choice(DATES)
    company = random.randint(30, 160)
    title = f"2027届毕业生秋季校园招聘会将于{date}举行"
    content = (
        f"为促进毕业生高质量就业，{dept}联合{random.randint(3, 12)}家行业企业，"
        f"于{date}{random.choice(TIMES)}在{random.choice(PLACES)}举办秋季校园招聘会。"
        f"本次招聘会预计提供岗位{company * 8}余个，覆盖{random.choice(MAJORS)}、"
        f"软件开发、数据分析、财务管理等方向。请同学们提前准备简历，"
        f"着正装参加，现场设有简历诊断与面试指导专区。"
    )
    return title, content, "就业招聘", "校园新闻"


def comment():
    pos = random.random() > 0.45
    theme = random.choice([
        ("食堂", "菜品种类", "价格", "卫生", "排队时间"),
        ("宿舍", "住宿条件", "热水供应", "网络信号", "维修响应"),
        ("课程", "课程安排", "教师讲解", "作业量", "实践环节"),
        ("校园服务", "图书馆开放时间", "快递点位置", "校园卡办理", "医务室服务"),
    ])
    obj, aspect1, aspect2, aspect3, aspect4 = theme
    if pos:
        title = f"关于{obj}{aspect1}的真实体验分享"
        content = (
            f"这段时间对{obj}的{aspect1}印象不错。首先{aspect2}比之前改善明显，"
            f"{aspect3}也有所提升，工作人员态度耐心。整体体验超出预期，"
            f"希望继续保持，也建议在高峰期适当增加人手。"
        )
        cat = "正向评价"
    else:
        title = f"{obj}{aspect1}存在的问题与建议"
        content = (
            f"最近{obj}的{aspect1}确实有些问题。{aspect2}不太稳定，{aspect3}也跟不上需求，"
            f"{aspect4}效率偏低。多次反映后改善不明显，建议管理部门尽快排查，"
            f"给出明确的整改时间表，并公开反馈渠道。"
        )
        cat = "负向评价"
    return title, content, cat, "评论文本"


def neutral_comment():
    theme = random.choice(["食堂新菜品", "图书馆新系统", "校园网升级", "宿舍维修", "课程改革"])
    title = f"关于{theme}的一些观察"
    content = (
        f"最近学校推进了{theme}相关工作，从实际使用情况看有变化也有待观察的地方。"
        f"一方面流程比过去清晰，另一方面细节执行还需要时间磨合。"
        f"建议多收集学生意见，分阶段评估效果，避免一次性铺开。"
    )
    return title, content, "中性评价", "评论文本"


def faq():
    q = random.choice([
        ("国家奖学金申请需要哪些材料", "需要提交学习成绩单、获奖证书复印件、个人陈述一份、家庭情况说明，由所在学院初审后统一报送学生工作处。"),
        ("补办学生证需要多长时间", "携带本人身份证到学生工作处窗口提交申请，一般三个工作日内可领取新证。"),
        ("图书馆借书逾期会怎样", "逾期将暂停借阅权限，按每天0.2元计收滞纳金，归还并缴清后恢复权限。"),
        ("如何申请缓考", "需在考试前三个工作日提交书面申请，附相关证明材料，经任课教师与学院审核后报教务处备案。"),
        ("校园卡丢失怎么挂失", "可通过校园卡自助终端或信息中心线上服务挂失，挂失后到服务窗口补办新卡。"),
        ("宿舍报修流程是什么", "在后勤保障中心公众号提交报修单，注明楼栋房间与故障类型，维修人员一般24小时内上门。"),
        ("转专业需要什么条件", "需符合学校转专业管理办法，一般在第一学年末申请，要求无违纪记录且成绩排名靠前。"),
        ("四六级考试怎么报名", "通过全国大学英语四六级考试报名系统线上报名，缴费成功后按通知参加考试。"),
    ])
    title = f"常见问题：{q[0]}"
    return title, q[1], "常见问题", "FAQ"


GENERATORS = [
    (notice, 90), (course_notice, 30), (exam_notice, 20), (life_notice, 10),
    (news, 40), (lecture, 30), (job_fair, 20),
    (comment, 90), (neutral_comment, 40),
    (faq, 40),
]


DATE_SUFFIXES = [f"（{m}月{d}日）" for m in (11, 12) for d in range(1, 29)]


def build(count):
    items = []
    titles = set()
    attempt = 0
    max_attempt = count * 60
    while len(items) < count and attempt < max_attempt:
        attempt += 1
        gen, _ = random.choice(GENERATORS)
        title, content, category, source = gen()
        # 只按标题唯一性去重：模板类语料开头固定，若按正文前缀去重会把同模板大片丢弃，
        # 导致权重高的生成器反而产出很少（早期版本就是这么把“奖助学金”压到 6 条的）
        final_title = title
        if final_title in titles:
            # FAQ 的标题就是问题本身，不适合加日期后缀，每种问题只保留一条
            if gen is faq:
                continue
            final_title = None
            for _ in range(20):
                candidate = title + random.choice(DATE_SUFFIXES)
                if candidate not in titles:
                    final_title = candidate
                    break
            if final_title is None:
                continue
        titles.add(final_title)
        items.append({
            "title": final_title, "content": content, "category": category, "source": source
        })
    return items


def post(item):
    data = json.dumps(item, ensure_ascii=False).encode("utf-8")
    req = urllib.request.Request(API, data=data, method="POST",
                                 headers={"Content-Type": "application/json;charset=utf-8"})
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.loads(resp.read().decode("utf-8"))


def main():
    count = int(sys.argv[1]) if len(sys.argv) > 1 else 500
    items = build(count)
    print(f"生成 {len(items)} 条语料，开始导入 ...")
    ok = 0
    fail = 0
    for i, item in enumerate(items, 1):
        try:
            r = post(item)
            if r.get("code") == 0:
                ok += 1
            else:
                fail += 1
        except Exception as e:
            fail += 1
            if fail <= 3:
                print(f"  失败: {e}")
        if i % 50 == 0:
            print(f"  进度 {i}/{len(items)}，成功 {ok}，失败 {fail}")
        time.sleep(0.01)
    print(f"导入完成：成功 {ok} 条，失败 {fail} 条")


if __name__ == "__main__":
    main()
