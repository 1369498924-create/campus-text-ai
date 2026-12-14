-- 校园文本分析系统 · 中文数据库建表脚本（19 张表，由实际库导出）
CREATE DATABASE IF NOT EXISTS `校园文本分析库` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE `校园文本分析库`;

DROP TABLE IF EXISTS `关键词记录`;
CREATE TABLE `关键词记录` (
  `编号` bigint NOT NULL AUTO_INCREMENT,
  `文档编号` bigint DEFAULT NULL,
  `算法` varchar(20) DEFAULT NULL COMMENT 'TFIDF/TEXTRANK/YAKE',
  `关键词明细` longtext COMMENT '关键词与权重',
  `取词数` int DEFAULT '10',
  `耗时毫秒` int DEFAULT '0',
  `创建时间` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`编号`),
  KEY `idx_doc` (`文档编号`)
) ENGINE=InnoDB AUTO_INCREMENT=5 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='关键词提取记录表';

DROP TABLE IF EXISTS `分类记录`;
CREATE TABLE `分类记录` (
  `编号` bigint NOT NULL AUTO_INCREMENT,
  `文档编号` bigint DEFAULT NULL,
  `模型` varchar(50) DEFAULT NULL COMMENT 'TFIDF-SVM/BERT',
  `标签` varchar(50) DEFAULT NULL COMMENT '预测类别',
  `得分` decimal(6,4) DEFAULT '0.0000',
  `概率明细` text COMMENT '各类别概率',
  `耗时毫秒` int DEFAULT '0',
  `创建时间` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`编号`),
  KEY `idx_doc` (`文档编号`),
  KEY `idx_label` (`标签`)
) ENGINE=InnoDB AUTO_INCREMENT=6 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文本分类记录表';

DROP TABLE IF EXISTS `分词记录`;
CREATE TABLE `分词记录` (
  `编号` bigint NOT NULL AUTO_INCREMENT,
  `文档编号` bigint DEFAULT NULL,
  `算法` varchar(20) NOT NULL COMMENT 'JIEBA/HANLP/COMPARE',
  `参数` text COMMENT '词典、模式等参数',
  `结果` longtext COMMENT '分词与词性结果',
  `词数` int DEFAULT '0',
  `耗时毫秒` int DEFAULT '0',
  `创建时间` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`编号`),
  KEY `idx_doc` (`文档编号`),
  KEY `idx_algo` (`算法`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='分词记录表';

DROP TABLE IF EXISTS `后台任务`;
CREATE TABLE `后台任务` (
  `编号` bigint NOT NULL AUTO_INCREMENT,
  `任务类型` varchar(50) NOT NULL COMMENT 'CLUSTER/SUMMARY/RAG/REPORT',
  `入参` text,
  `状态` varchar(20) DEFAULT 'PENDING' COMMENT 'PENDING/RUNNING/SUCCESS/FAILED',
  `进度` int DEFAULT '0',
  `结果` longtext,
  `错误信息` text,
  `创建时间` datetime DEFAULT CURRENT_TIMESTAMP,
  `完成时间` datetime DEFAULT NULL,
  PRIMARY KEY (`编号`),
  KEY `idx_status` (`状态`),
  KEY `idx_type` (`任务类型`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='异步任务表';

DROP TABLE IF EXISTS `实体识别记录`;
CREATE TABLE `实体识别记录` (
  `编号` bigint NOT NULL AUTO_INCREMENT,
  `文档编号` bigint DEFAULT NULL,
  `算法` varchar(30) DEFAULT NULL COMMENT 'HANLP/BERT-CRF',
  `实体明细` longtext COMMENT '实体列表：文本、类型、起止、置信度',
  `实体数量` int DEFAULT '0',
  `耗时毫秒` int DEFAULT '0',
  `创建时间` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`编号`),
  KEY `idx_doc` (`文档编号`)
) ENGINE=InnoDB AUTO_INCREMENT=7 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='命名实体识别记录表';

DROP TABLE IF EXISTS `情感分析记录`;
CREATE TABLE `情感分析记录` (
  `编号` bigint NOT NULL AUTO_INCREMENT,
  `文档编号` bigint DEFAULT NULL,
  `模型` varchar(50) DEFAULT NULL,
  `极性` varchar(20) DEFAULT NULL COMMENT '正向/中性/负向',
  `得分` decimal(6,4) DEFAULT '0.0000',
  `情感明细` text COMMENT '细粒度情绪维度得分',
  `耗时毫秒` int DEFAULT '0',
  `创建时间` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`编号`),
  KEY `idx_doc` (`文档编号`),
  KEY `idx_polarity` (`极性`)
) ENGINE=InnoDB AUTO_INCREMENT=9 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='情感分析记录表';

DROP TABLE IF EXISTS `摘要记录`;
CREATE TABLE `摘要记录` (
  `编号` bigint NOT NULL AUTO_INCREMENT,
  `文档编号` bigint DEFAULT NULL,
  `模式` varchar(20) DEFAULT NULL COMMENT 'EXTRACT/ABSTRACT',
  `摘要正文` longtext,
  `评估指标` text COMMENT 'ROUGE 等指标',
  `耗时毫秒` int DEFAULT '0',
  `创建时间` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`编号`),
  KEY `idx_doc` (`文档编号`)
) ENGINE=InnoDB AUTO_INCREMENT=8 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='摘要记录表';

DROP TABLE IF EXISTS `文档`;
CREATE TABLE `文档` (
  `编号` bigint NOT NULL AUTO_INCREMENT,
  `标题` varchar(200) DEFAULT '' COMMENT '标题',
  `正文` longtext COMMENT '原文',
  `分词内容` longtext COMMENT '分词结果（空格分隔，供 Lucene 索引）',
  `分类` varchar(50) DEFAULT '未分类' COMMENT '主题标签',
  `来源` varchar(50) DEFAULT '手动录入' COMMENT '来源类型',
  `来源编号` bigint DEFAULT NULL COMMENT '关联 corpus_source.id',
  `已删除` bit(1) DEFAULT NULL,
  `创建时间` datetime DEFAULT CURRENT_TIMESTAMP,
  `更新时间` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`编号`),
  KEY `idx_category` (`分类`),
  KEY `idx_source` (`来源`),
  KEY `idx_created` (`创建时间`)
) ENGINE=InnoDB AUTO_INCREMENT=504 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='语料文档表';

DROP TABLE IF EXISTS `文档分段`;
CREATE TABLE `文档分段` (
  `编号` bigint NOT NULL AUTO_INCREMENT,
  `文档编号` bigint NOT NULL,
  `段号` int NOT NULL COMMENT '段落序号',
  `正文` text COMMENT '切分后的段落',
  `字数` int DEFAULT '0',
  `向量编号` varchar(64) DEFAULT '' COMMENT '向量索引标识',
  `创建时间` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`编号`),
  KEY `idx_doc` (`文档编号`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文档切分块表';

DROP TABLE IF EXISTS `检索日志`;
CREATE TABLE `检索日志` (
  `编号` bigint NOT NULL AUTO_INCREMENT,
  `检索词` varchar(500) NOT NULL,
  `模式` varchar(30) DEFAULT 'BM25' COMMENT 'BM25/KNN/HYBRID',
  `取回数` int DEFAULT '10',
  `命中数` int DEFAULT '0',
  `召回明细` longtext COMMENT '多路召回与融合得分',
  `耗时毫秒` int DEFAULT '0',
  `创建时间` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`编号`),
  KEY `idx_mode` (`模式`)
) ENGINE=InnoDB AUTO_INCREMENT=9 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='检索日志表';

DROP TABLE IF EXISTS `模型配置`;
CREATE TABLE `模型配置` (
  `编号` bigint NOT NULL AUTO_INCREMENT,
  `名称` varchar(100) NOT NULL,
  `任务` varchar(50) DEFAULT NULL COMMENT 'EMBED/CLASSIFY/NER/GENERATE/RERANK',
  `类型` varchar(20) DEFAULT NULL COMMENT 'GGUF/ONNX/PICKLE',
  `路径` varchar(300) DEFAULT NULL COMMENT '模型文件路径',
  `参数` text,
  `启用` tinyint DEFAULT '1',
  `创建时间` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`编号`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='模型配置表';

DROP TABLE IF EXISTS `生成报告`;
CREATE TABLE `生成报告` (
  `编号` bigint NOT NULL AUTO_INCREMENT,
  `标题` varchar(200) DEFAULT NULL,
  `意图` varchar(50) DEFAULT NULL COMMENT '识别出的意图',
  `工具链` text COMMENT '调用的工具链与参数',
  `正文` longtext COMMENT '生成的报告正文',
  `创建时间` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`编号`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='智能体报告表';

DROP TABLE IF EXISTS `系统用户`;
CREATE TABLE `系统用户` (
  `编号` bigint NOT NULL AUTO_INCREMENT,
  `账号` varchar(50) NOT NULL COMMENT '登录名',
  `密码` varchar(100) NOT NULL COMMENT 'BCrypt 密文',
  `昵称` varchar(50) DEFAULT '' COMMENT '昵称',
  `角色` varchar(20) DEFAULT 'STUDENT' COMMENT 'STUDENT/ADMIN',
  `状态` tinyint DEFAULT '1' COMMENT '1正常 0禁用',
  `创建时间` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`编号`),
  UNIQUE KEY `username` (`账号`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户表';

DROP TABLE IF EXISTS `系统角色`;
CREATE TABLE `系统角色` (
  `编号` bigint NOT NULL AUTO_INCREMENT,
  `编码` varchar(20) NOT NULL,
  `名称` varchar(50) NOT NULL,
  `备注` varchar(200) DEFAULT '',
  `创建时间` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`编号`),
  UNIQUE KEY `code` (`编码`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色表';

DROP TABLE IF EXISTS `聚类批次`;
CREATE TABLE `聚类批次` (
  `编号` bigint NOT NULL AUTO_INCREMENT,
  `名称` varchar(100) DEFAULT NULL COMMENT '聚类批次名',
  `算法` varchar(30) DEFAULT NULL COMMENT 'KMEANS/HDBSCAN',
  `簇数` int DEFAULT '0',
  `参数` text,
  `质量分` decimal(6,4) DEFAULT '0.0000' COMMENT '轮廓系数',
  `文档数` int DEFAULT '0',
  `耗时毫秒` int DEFAULT '0',
  `创建时间` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`编号`)
) ENGINE=InnoDB AUTO_INCREMENT=5 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='聚类批次表';

DROP TABLE IF EXISTS `聚类结果项`;
CREATE TABLE `聚类结果项` (
  `编号` bigint NOT NULL AUTO_INCREMENT,
  `批次编号` bigint NOT NULL,
  `文档编号` bigint NOT NULL,
  `簇编号` int DEFAULT '0',
  `距离` decimal(8,4) DEFAULT '0.0000',
  `创建时间` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`编号`),
  KEY `idx_run` (`批次编号`),
  KEY `idx_doc` (`文档编号`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='聚类成员表';

DROP TABLE IF EXISTS `语料来源`;
CREATE TABLE `语料来源` (
  `编号` bigint NOT NULL AUTO_INCREMENT,
  `名称` varchar(100) NOT NULL COMMENT '来源名称',
  `类型` varchar(30) DEFAULT '通知公告' COMMENT '通知公告/校园新闻/评论文本/课程资料/FAQ',
  `说明` varchar(300) DEFAULT '',
  `文档数` int DEFAULT '0',
  `创建时间` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`编号`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='语料来源表';

DROP TABLE IF EXISTS `问答会话`;
CREATE TABLE `问答会话` (
  `编号` bigint NOT NULL AUTO_INCREMENT,
  `用户编号` bigint DEFAULT NULL,
  `标题` varchar(100) DEFAULT '新会话',
  `创建时间` datetime DEFAULT CURRENT_TIMESTAMP,
  `更新时间` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`编号`)
) ENGINE=InnoDB AUTO_INCREMENT=5 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='问答会话表';

DROP TABLE IF EXISTS `问答消息`;
CREATE TABLE `问答消息` (
  `编号` bigint NOT NULL AUTO_INCREMENT,
  `会话编号` bigint NOT NULL,
  `角色` varchar(20) DEFAULT NULL COMMENT 'user/assistant',
  `正文` text,
  `引用来源` longtext COMMENT '引用片段与原文出处',
  `模型` varchar(50) DEFAULT NULL,
  `耗时毫秒` int DEFAULT '0',
  `创建时间` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`编号`),
  KEY `idx_session` (`会话编号`)
) ENGINE=InnoDB AUTO_INCREMENT=7 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='问答消息表';

