-- ============================================================
-- 知析 CampusText AI 数据库结构
-- 库名：campus_nlp  字符集：utf8mb4
-- 共 19 张表，覆盖语料管理、五大分析功能、检索、问答、任务与模型配置
-- ============================================================

SET NAMES utf8mb4;

-- ---------- 1. 用户与角色（辅助功能）----------
CREATE TABLE IF NOT EXISTS sys_user (
    id          BIGINT       AUTO_INCREMENT PRIMARY KEY,
    username    VARCHAR(50)  NOT NULL UNIQUE COMMENT '登录名',
    password    VARCHAR(100) NOT NULL COMMENT 'BCrypt 密文',
    nickname    VARCHAR(50)  DEFAULT '' COMMENT '昵称',
    role        VARCHAR(20)  DEFAULT 'STUDENT' COMMENT 'STUDENT/ADMIN',
    status      TINYINT      DEFAULT 1 COMMENT '1正常 0禁用',
    created_at  DATETIME     DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表';

CREATE TABLE IF NOT EXISTS sys_role (
    id          BIGINT      AUTO_INCREMENT PRIMARY KEY,
    code        VARCHAR(20) NOT NULL UNIQUE,
    name        VARCHAR(50) NOT NULL,
    remark      VARCHAR(200) DEFAULT '',
    created_at  DATETIME    DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色表';

-- ---------- 2. 语料库与知识库 ----------
CREATE TABLE IF NOT EXISTS corpus_source (
    id          BIGINT       AUTO_INCREMENT PRIMARY KEY,
    name        VARCHAR(100) NOT NULL COMMENT '来源名称',
    type        VARCHAR(30)  DEFAULT '通知公告' COMMENT '通知公告/校园新闻/评论文本/课程资料/FAQ',
    description VARCHAR(300) DEFAULT '',
    doc_count   INT          DEFAULT 0,
    created_at  DATETIME     DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='语料来源表';

CREATE TABLE IF NOT EXISTS document (
    id           BIGINT       AUTO_INCREMENT PRIMARY KEY,
    title        VARCHAR(200) DEFAULT '' COMMENT '标题',
    content      LONGTEXT     COMMENT '原文',
    seg_content  LONGTEXT     COMMENT '分词结果（空格分隔，供 Lucene 索引）',
    category     VARCHAR(50)  DEFAULT '未分类' COMMENT '主题标签',
    source       VARCHAR(50)  DEFAULT '手动录入' COMMENT '来源类型',
    source_id    BIGINT       DEFAULT NULL COMMENT '关联 corpus_source.id',
    deleted      TINYINT      DEFAULT 0,
    created_at   DATETIME     DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_category (category),
    INDEX idx_source (source),
    INDEX idx_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='语料文档表';

CREATE TABLE IF NOT EXISTS doc_chunk (
    id          BIGINT      AUTO_INCREMENT PRIMARY KEY,
    doc_id      BIGINT      NOT NULL,
    chunk_no    INT         NOT NULL COMMENT '段落序号',
    content     TEXT        COMMENT '切分后的段落',
    char_len    INT         DEFAULT 0,
    vector_id   VARCHAR(64) DEFAULT '' COMMENT '向量索引标识',
    created_at  DATETIME    DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_doc (doc_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='文档切分块表';

-- ---------- 3. 分词与词法 ----------
CREATE TABLE IF NOT EXISTS tokenize_record (
    id          BIGINT      AUTO_INCREMENT PRIMARY KEY,
    doc_id      BIGINT      DEFAULT NULL,
    algorithm   VARCHAR(20) NOT NULL COMMENT 'JIEBA/HANLP/COMPARE',
    params_json TEXT        COMMENT '词典、模式等参数',
    result_json LONGTEXT    COMMENT '分词与词性结果',
    token_count INT         DEFAULT 0,
    cost_ms     INT         DEFAULT 0,
    created_at  DATETIME    DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_doc (doc_id),
    INDEX idx_algo (algorithm)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='分词记录表';

-- ---------- 4. 命名实体识别 ----------
CREATE TABLE IF NOT EXISTS ner_record (
    id           BIGINT      AUTO_INCREMENT PRIMARY KEY,
    doc_id       BIGINT      DEFAULT NULL,
    algorithm    VARCHAR(30) COMMENT 'HANLP/BERT-CRF',
    entity_json  LONGTEXT    COMMENT '实体列表：文本、类型、起止、置信度',
    entity_count INT         DEFAULT 0,
    cost_ms      INT         DEFAULT 0,
    created_at   DATETIME    DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_doc (doc_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='命名实体识别记录表';

-- ---------- 5. 关键词提取 ----------
CREATE TABLE IF NOT EXISTS keyword_record (
    id            BIGINT      AUTO_INCREMENT PRIMARY KEY,
    doc_id        BIGINT      DEFAULT NULL,
    algorithm     VARCHAR(20) COMMENT 'TFIDF/TEXTRANK/YAKE',
    keywords_json LONGTEXT    COMMENT '关键词与权重',
    top_n         INT         DEFAULT 10,
    cost_ms       INT         DEFAULT 0,
    created_at    DATETIME    DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_doc (doc_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='关键词提取记录表';

-- ---------- 6. 文本分类 ----------
CREATE TABLE IF NOT EXISTS classify_record (
    id         BIGINT       AUTO_INCREMENT PRIMARY KEY,
    doc_id     BIGINT       DEFAULT NULL,
    model      VARCHAR(50)  COMMENT 'TFIDF-SVM/BERT',
    label      VARCHAR(50)  COMMENT '预测类别',
    score      DECIMAL(6,4) DEFAULT 0,
    probs_json TEXT         COMMENT '各类别概率',
    cost_ms    INT          DEFAULT 0,
    created_at DATETIME     DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_doc (doc_id),
    INDEX idx_label (label)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='文本分类记录表';

-- ---------- 7. 情感与情绪 ----------
CREATE TABLE IF NOT EXISTS sentiment_record (
    id           BIGINT      AUTO_INCREMENT PRIMARY KEY,
    doc_id       BIGINT      DEFAULT NULL,
    model        VARCHAR(50),
    polarity     VARCHAR(20) COMMENT '正向/中性/负向',
    score        DECIMAL(6,4) DEFAULT 0,
    emotion_json TEXT        COMMENT '细粒度情绪维度得分',
    cost_ms      INT         DEFAULT 0,
    created_at   DATETIME    DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_doc (doc_id),
    INDEX idx_polarity (polarity)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='情感分析记录表';

-- ---------- 8. 文本聚类 ----------
CREATE TABLE IF NOT EXISTS cluster_run (
    id            BIGINT      AUTO_INCREMENT PRIMARY KEY,
    name          VARCHAR(100) COMMENT '聚类批次名',
    algorithm     VARCHAR(30) COMMENT 'KMEANS/HDBSCAN',
    k             INT         DEFAULT 0,
    params_json   TEXT,
    quality_score DECIMAL(6,4) DEFAULT 0 COMMENT '轮廓系数',
    doc_count     INT         DEFAULT 0,
    cost_ms       INT         DEFAULT 0,
    created_at    DATETIME    DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='聚类批次表';

CREATE TABLE IF NOT EXISTS cluster_item (
    id         BIGINT  AUTO_INCREMENT PRIMARY KEY,
    run_id     BIGINT  NOT NULL,
    doc_id     BIGINT  NOT NULL,
    cluster_no INT     DEFAULT 0,
    distance   DECIMAL(8,4) DEFAULT 0,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_run (run_id),
    INDEX idx_doc (doc_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='聚类成员表';

-- ---------- 9. 检索 ----------
CREATE TABLE IF NOT EXISTS retrieval_log (
    id         BIGINT       AUTO_INCREMENT PRIMARY KEY,
    query      VARCHAR(500) NOT NULL,
    mode       VARCHAR(30)  DEFAULT 'BM25' COMMENT 'BM25/KNN/HYBRID',
    top_k      INT          DEFAULT 10,
    hit_count  INT          DEFAULT 0,
    recall_json LONGTEXT    COMMENT '多路召回与融合得分',
    cost_ms    INT          DEFAULT 0,
    created_at DATETIME     DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_mode (mode)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='检索日志表';

-- ---------- 10. 智能问答 ----------
CREATE TABLE IF NOT EXISTS qa_session (
    id         BIGINT  AUTO_INCREMENT PRIMARY KEY,
    user_id    BIGINT  DEFAULT NULL,
    title      VARCHAR(100) DEFAULT '新会话',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='问答会话表';

CREATE TABLE IF NOT EXISTS qa_message (
    id             BIGINT      AUTO_INCREMENT PRIMARY KEY,
    session_id     BIGINT      NOT NULL,
    role           VARCHAR(20) COMMENT 'user/assistant',
    content        TEXT,
    citations_json LONGTEXT    COMMENT '引用片段与原文出处',
    model          VARCHAR(50),
    cost_ms        INT         DEFAULT 0,
    created_at     DATETIME    DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_session (session_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='问答消息表';

-- ---------- 11. 摘要 ----------
CREATE TABLE IF NOT EXISTS summary_record (
    id           BIGINT      AUTO_INCREMENT PRIMARY KEY,
    doc_id       BIGINT      DEFAULT NULL,
    mode         VARCHAR(20) COMMENT 'EXTRACT/ABSTRACT',
    summary_text LONGTEXT,
    rouge_json   TEXT        COMMENT 'ROUGE 等指标',
    cost_ms      INT         DEFAULT 0,
    created_at   DATETIME    DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_doc (doc_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='摘要记录表';

-- ---------- 12. 智能体报告 ----------
CREATE TABLE IF NOT EXISTS agent_report (
    id          BIGINT      AUTO_INCREMENT PRIMARY KEY,
    title       VARCHAR(200),
    intent      VARCHAR(50) COMMENT '识别出的意图',
    tools_json  TEXT        COMMENT '调用的工具链与参数',
    content     LONGTEXT    COMMENT '生成的报告正文',
    created_at  DATETIME    DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='智能体报告表';

-- ---------- 13. 异步任务 ----------
CREATE TABLE IF NOT EXISTS task_job (
    id          BIGINT      AUTO_INCREMENT PRIMARY KEY,
    job_type    VARCHAR(50) NOT NULL COMMENT 'CLUSTER/SUMMARY/RAG/REPORT',
    payload_json TEXT,
    status      VARCHAR(20) DEFAULT 'PENDING' COMMENT 'PENDING/RUNNING/SUCCESS/FAILED',
    progress    INT         DEFAULT 0,
    result_json LONGTEXT,
    error_msg   TEXT,
    created_at  DATETIME    DEFAULT CURRENT_TIMESTAMP,
    finished_at DATETIME    DEFAULT NULL,
    INDEX idx_status (status),
    INDEX idx_type (job_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='异步任务表';

-- ---------- 14. 模型配置 ----------
CREATE TABLE IF NOT EXISTS model_config (
    id          BIGINT      AUTO_INCREMENT PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    task        VARCHAR(50) COMMENT 'EMBED/CLASSIFY/NER/GENERATE/RERANK',
    type        VARCHAR(20) COMMENT 'GGUF/ONNX/PICKLE',
    path        VARCHAR(300) COMMENT '模型文件路径',
    params_json TEXT,
    enabled     TINYINT     DEFAULT 1,
    created_at  DATETIME    DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='模型配置表';
