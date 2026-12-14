# 知析 CampusText AI · 校园文本智能分析系统

校园多源文本的采集、理解、组织与生成一体化平台，覆盖分词、关键词提取、命名实体识别、文本分类、情感分析、聚类、摘要、检索增强问答、报告与内容创作共十余项 NLP 能力。

- **后端**：Spring Boot 3.5.0 + Java 21
- **前端**：原生 HTML / CSS / JavaScript（外置 `web/` 目录，无需构建）
- **存储与检索**：MySQL 8 + Lucene 9.11.1（BM25）
- **算法**：HanLP portable-1.8.4、jieba-analysis 1.0.2、朴素贝叶斯、K-Means、TextRank、情感词典、RRF 融合
- **生成模型**：本地 Qwen2.5-7B-Instruct（llama.cpp，OpenAI 兼容协议）
- **推理服务**：Python 3.11 + FastAPI（`python-infer/`，预留的模型前向计算微服务，当前主流程未调用，见第七节）

> 接口清单、功能设计与常见问题的详细说明见 [`项目说明.md`](项目说明.md)。

---

## 一、目录结构

```
campus-text-ai/
├── src/main/java/com/campus/textai/     Java 业务与算法内核
│   ├── controller/                      12 个 REST 控制器
│   ├── service/                         各功能服务实现
│   ├── nlp/                             算法模块（分词/关键词/聚类/摘要/检索/LLM 客户端）
│   ├── entity/ repository/ dto/ common/ 数据与通用层
├── src/main/resources/application.yml   全部配置项（端口、数据源、模型地址、参数）
├── web/                                 前端页面（index.html + css + js）
├── python-infer/                        Python 推理微服务源码与依赖
│   ├── app.py                           FastAPI 入口
│   └── requirements.txt                 依赖清单（固定版本）
├── scripts/
│   ├── 数据库建表.sql                    19 张表建表脚本（部署时执行）
│   ├── 生成校园语料.py                   示例语料生成与导入
│   ├── start.ps1 / stop.ps1             一键启停
│   ├── 历史脚本/                         一次性脚本，已执行完毕，勿重复运行
│   │   ├── 中文库迁移.sql                英文库表名 → 中文库表名
│   │   └── 编号重排.sql                  编号 1..505 压成 1..503 连续
├── data/
│   ├── 历史备份/                         改造前的旧库快照（仅存档，不能直接导入现库）
│   │   ├── 备份_campus_nlp_改造前.sql    英文库名 campus_nlp 的整库快照
│   │   └── 备份_旧语料_20261203.sql      旧库 document 表的语料数据
│   ├── raw/ processed/                  原始与处理中间数据（空目录占位，不入库）
│   └── index/                           Lucene 索引（运行时生成，不入库）
├── docs/figures/                        文档配图
├── pom.xml                              Maven 依赖清单（含全部版本号）
├── 启动系统.bat / 停止系统.bat            一键启动 / 停止
└── 项目说明.md                           接口与功能详细说明
```

---

## 二、环境要求

| 组件 | 版本要求 | 说明 |
|---|---|---|
| JDK | **21**（Maven 编译级别 `release 21`） | 已在 JDK 21 / 25 上编译通过 |
| Maven | 3.8 及以上 | 用于打包，或直接用 IDEA 内置 Maven |
| MySQL | 8.0 | 已在 8.0.43 上验证 |
| Python | 3.11（3.10+ 可用） | 仅推理微服务需要 |
| llama.cpp | 任意近期版本，需支持 `--alias` 参数 | 可选，缺失时生成类功能降级 |
| 本地大模型 | Qwen2.5-7B-Instruct，GGUF 量化 **Q4_K_M** | 可选，缺失时关键词/分类/检索等不依赖模型的功能仍可用 |

浏览器要求 Chrome / Edge 等现代浏览器，需支持 ES6。

---

## 三、安装

### 1. 数据库

```powershell
# 建库（字符集必须 utf8mb4）
mysql -u root -p -e "CREATE DATABASE IF NOT EXISTS 校园文本分析库 DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"

# 导入表结构（19 张表）
mysql -u root -p 校园文本分析库 -e "source scripts/数据库建表.sql"

# 创建业务账号（不要用 root 跑业务）
mysql -u root -p -e "CREATE USER IF NOT EXISTS 'campus'@'localhost' IDENTIFIED BY '<你的密码>'; GRANT ALL PRIVILEGES ON 校园文本分析库.* TO 'campus'@'localhost'; FLUSH PRIVILEGES;"
```

> `mysql` 命令行对含中文的路径支持不佳，若报 `Failed to open file`，先把 sql 复制到 `D:\` 等纯英文路径再 `source`。

### 2. 后端依赖与打包

```powershell
mvn -B -DskipTests package
```

产物：`target/校园文本智能分析系统.jar`。

### 3. 推理服务依赖

```powershell
cd python-infer
python -m pip install -r requirements.txt
```

### 4. 本地大模型（可选）

下载 `Qwen2.5-7B-Instruct-Q4_K_M.gguf` 与 llama.cpp 发布包，按下面命令启动，监听 `127.0.0.1:11434`：

```powershell
llama-server.exe -m Qwen2.5-7B-Instruct-Q4_K_M.gguf --host 127.0.0.1 --port 11434 -ngl 99 -c 4096 --alias qwen2.5-7b-instruct
```

`--alias` 必须与 `application.yml` 中 `app.llm.model` 一致，否则请求会 404。

---

## 四、启动

### 方式一：一键启动（需先改路径）

双击 **`启动系统.bat`**，脚本按「本地大模型 → 推理服务 → 主服务」顺序拉起，25 秒后打开 <http://localhost:8080>。停止用 **`停止系统.bat`**。

> ⚠️ `scripts/start.ps1` 顶部有 4 个绝对路径是为作者本机写死的，**换机器必须先改**：
>
> | 变量 | 含义 |
> |---|---|
> | `$llmExe` / `$llmModel` / `$llmWork` | llama-server 可执行文件、GGUF 模型、工作目录 |
> | `$pyProj` | 推理服务目录，默认指向 `python-infer` 的上级，可改为 `Join-Path $proj 'python-infer'` |
> | `$pyExe` | Python 解释器 |
> | `$javaExe` / `$mvnExe` | JDK 与 Maven 路径 |
>
> 路径不存在时脚本会跳过对应组件并给出提示，不会直接崩溃。

### 方式二：手动逐条启动

```powershell
# 1) 推理服务（窗口一，可选，当前主流程未调用）
cd python-infer
python -m uvicorn app:app --host 127.0.0.1 --port 8001

# 2) 主服务（窗口二）
java -jar target\校园文本智能分析系统.jar

# 3) 浏览器
start http://localhost:8080
```

在 IDEA 中直接运行 `CampusTextAiApplication` 亦可，效果等同方式二的第 2 步。

### 端口占用

| 端口 | 用途 |
|---|---|
| 8080 | Spring Boot 主服务 / Web 页面 |
| 8001 | Python 推理服务 |
| 11434 | 本地大模型（llama.cpp） |
| 3306 | MySQL |

---

## 五、数据准备与示例数据

**系统不附带真实校园数据，两种方式二选一。**

### 方式 A：一键生成示例语料（推荐）

主服务启动后执行，脚本会调用接口写入并自动建索引：

```powershell
python scripts\生成校园语料.py 500
```

生成约 500 条模拟语料，覆盖四类来源、11 个主题（奖助学金、教学安排、考试安排、校园生活、校园新闻、学术讲座、就业招聘、常见问题、正向/负向/中性评价）。

### 方式 B：从历史备份恢复（不推荐，仅供迁移参考）

`data/历史备份/` 下两份 SQL 是**中文化改造之前**的快照，里面是英文库名 `campus_nlp` 和英文表名 `document`/`document_id` 等，**不能直接 source 到 `校园文本分析库`**（表名、字段名已全部中文，导进去只会多出一批英文表）。

要复用这批语料，正确顺序是：

1. 先执行 `scripts/数据库建表.sql` 建好 19 张中文表；
2. 用 `scripts/生成校园语料.py` 重新生成（推荐，最简单）；
3. 或手工把旧 dump 的 `document` 表数据按字段映射导入 `文档` 表（`id→编号`、`title→标题`、`content→正文`、`category→分类`、`source→来源`），导入后调一次重建索引。

```powershell
curl -X POST http://127.0.0.1:8080/api/检索/重建
```

### 索引说明

Lucene 索引在 `data/index/`，属于运行时产物，不入版本库；首次启动或换机器后执行一次上面的 rebuild 接口即可，约 500 条约 1 秒完成。

---

## 六、测试方法

仓库未内置单元测试，采用**接口级验证 + 页面走查**。全部接口有统一的 `{ code, msg, data, traceId, costMs }` 响应体，`code=0` 为成功。

### 1. 服务健康自检

```powershell
curl http://127.0.0.1:8080/api/检索/健康
```

返回数据库状态、文档数与索引数，三者的文档数应一致。

### 2. Swagger 在线调试

访问 <http://localhost:8080/swagger-ui/index.html>，可直接在页面上调用全部接口。

### 3. 分模块接口验证（可直接复制）

```powershell
# 分词（jieba / HanLP 双引擎对照）
curl "http://127.0.0.1:8080/api/语料/分词?text=关于2026年秋季学期国家助学金评审工作的通知"

# BM25 检索
curl "http://127.0.0.1:8080/api/检索/搜索?q=助学金&topK=5"

# 关键词提取
curl -X POST http://127.0.0.1:8080/api/关键词/提取 -H "Content-Type: application/json" -d "{\"text\":\"本学期期末考试安排已发布，请各学院及时通知学生查看考场信息。\"}"

# 分类：先训练，再预测
curl -X POST http://127.0.0.1:8080/api/分类/训练
curl -X POST http://127.0.0.1:8080/api/分类/预测 -H "Content-Type: application/json" -d "{\"text\":\"关于开展校园招聘会的通知\"}"

# 情感分析
curl -X POST http://127.0.0.1:8080/api/情感/分析 -H "Content-Type: application/json" -d "{\"text\":\"食堂新窗口的饭菜很好吃，价格也便宜。\"}"

# 聚类、摘要、RAG
curl -X POST http://127.0.0.1:8080/api/聚类/运行 -H "Content-Type: application/json" -d "{\"k\":5,\"topN\":10}"
curl -X POST http://127.0.0.1:8080/api/摘要/提取 -H "Content-Type: application/json" -d "{\"text\":\"<一段长文本>\"}"
curl -X POST http://127.0.0.1:8080/api/问答/提问 -H "Content-Type: application/json" -d "{\"question\":\"助学金什么时候发放？\"}"
```

> 注意：`/api/分类/评估` 会覆盖全局模型，评估完需重新 `train`。

### 4. 页面走查清单

| 页面 | 检查点 |
|---|---|
| 总览 | 语料文档数 = 检索索引数，健康检查为正常 |
| 语料库管理 | 分页、详情、导入、重复导入返回 409、重建索引 |
| 分词对照 | jieba 与 HanLP 结果并列显示且切分合理 |
| 检索 | 标题命中权重高于正文 |
| 各分析页 | 输入→结果→写入历史记录，历史页可查回 |
| 内容创作 | 生成开头 → 扩写 → 改写 → 送去分析，整链路可走通 |
| 生成类功能 | 未启动模型时返回 503 且提示明确，启动后恢复 |

---

## 七、外部依赖与模型说明

系统**不调用任何公网 API**，所有服务均在本机回环地址内，无需申请密钥或联网授权。

| 依赖 | 版本 | 部署位置 | 配置方法 | 访问条件 |
|---|---|---|---|---|
| MySQL | 8.0.43 | 本机 3306 | `application.yml` → `spring.datasource.*`，账号密码可用环境变量 `DB_USER` / `DB_PASSWORD` 覆盖 | 需先导入 `scripts/数据库建表.sql` |
| 本地大模型 | Qwen2.5-7B-Instruct **Q4_K_M**（GGUF），llama.cpp 服务端 | 本机 127.0.0.1:11434 | `application.yml` → `app.llm.base-url` / `app.llm.model` / `app.llm.max-tokens` / `app.llm.temperature`，也可用启动参数 `--app.llm.base-url=...` 覆盖 | 权重需自行下载，约 4.7 GB，遵循 Qwen 官方许可（Apache-2.0）；未启动时生成类接口返回 503 |
| Python 推理服务 | FastAPI 0.115.6 / uvicorn 0.34.0（见 `python-infer/requirements.txt`） | 本机 127.0.0.1:8001 | `app.infer.base-url` 为**预留配置项**，当前 Java 侧未发起调用；如需接入，自行在 service 中按该地址发起 HTTP 请求 | 仅本机回环，不连库、不联网；缺失不影响主流程 |
| Lucene | 9.11.1 | 本机 `data/index/` | `application.yml` → `app.lucene.index-dir` / `bm25-k1` / `bm25-b` | 无需外部服务，索引可重建 |
| HanLP / jieba | portable-1.8.4 / 1.0.2 | Maven 依赖内置 | `pom.xml` 已固定版本 | 离线可用 |
| 模型权重目录 | — | `python-infer/onnx/`、`python-infer/gguf/` | 见 `python-infer/app.py` | 当前推理服务仅转发文本请求，未加载独立权重；权重文件不入库 |

> `app.rag.*`（召回 / 重排 / 最终条数）在 `application.yml` 中给出默认值，属参数预留，效果以 `RagService` 内实现为准。`spring.servlet.multipart.max-file-size` 默认 20 MB。

---

## 八、安全与合规声明

- **不包含任何真实密钥**：仓库内无 API Key、无 Token、无证书私钥。`.gitignore` 已排除 `.env`、`*.local.yml`、`application-local.yml`、`*.key`、`*.pem`。
- **数据库口令**：`application.yml` 中的 `campus` 账号为本机开发默认值，仅授予 `校园文本分析库` 库权限；部署到其他环境请用环境变量 `DB_USER` / `DB_PASSWORD` 覆盖，勿沿用默认值。
- **不包含个人数据**：`data/` 下语料由 `scripts/生成校园语料.py` 模板生成，`data/历史备份/` 中的两份旧快照同为模拟语料，均不含真实姓名、学号、联系方式等可识别信息。
- **模型权重不入库**：`*.gguf`、`*.onnx`、`*.bin`、`*.pth`、`data/raw/`、`data/index/`、`target/`、`logs/` 均已忽略。
- 日志中不含请求正文全文与凭据；`logs/` 不入库。

---

## 九、常见问题

**1. 打开 8080 没反应** — 查 `logs/app.err.log`，最常见是 MySQL 未启动（`net start MySQL80`）。

**2. 生成类功能报 503** — 本地大模型未启动，确认 11434 端口在监听。

**3. 端口被占用** — `netstat -ano | findstr :8080` 找到 PID 后结束，或运行 `停止系统.bat`。

**4. 改了前端不生效** — `web/` 是外置目录，`cache.period: 0`，普通刷新即可，必要时 Ctrl+F5。

**5. 语料数与索引数不一致** — 调 `POST /api/检索/重建` 重建索引。

**6. 中文路径下 mysql 报错** — 把 sql 复制到英文路径再 `source`。

**7. 打包报 `release 21` 不支持** — JDK 版本低于 21，切换 `JAVA_HOME` 到 JDK 21+。