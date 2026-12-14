-- ============================================================
-- 一次性脚本（2026-12-14 已执行）：编号已由 1..505 压成 1..503 连续
-- 不要重复运行：末尾 AUTO_INCREMENT 会重置为 504，
-- 若之后已导入新语料（编号 504 起），再跑会造成主键冲突。
-- ============================================================

-- 语料编号重排：把 1..505 里的空号（502 从未使用、503 已物理删除）压掉，重排成 1..503 连续编号
-- 只动 文档 主键和 8 张记录表的 文档编号，不动任何正文内容
USE `校园文本分析库`;

DROP TABLE IF EXISTS `_编号对照`;
CREATE TABLE `_编号对照` (
  `旧编号` BIGINT NOT NULL,
  `新编号` BIGINT NOT NULL,
  PRIMARY KEY (`旧编号`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- 按原编号升序，重新发号 1、2、3…
INSERT INTO `_编号对照` (`旧编号`, `新编号`)
SELECT `编号`, ROW_NUMBER() OVER (ORDER BY `编号`)
FROM `文档`;

-- 先整体右移，腾出主键空间，避免更新时撞号
UPDATE `文档` SET `编号` = `编号` + 100000;

-- 8 张记录表跟着换号
UPDATE `关键词记录` t JOIN `_编号对照` m ON t.`文档编号` = m.`旧编号` SET t.`文档编号` = m.`新编号`;
UPDATE `分类记录` t JOIN `_编号对照` m ON t.`文档编号` = m.`旧编号` SET t.`文档编号` = m.`新编号`;
UPDATE `分词记录` t JOIN `_编号对照` m ON t.`文档编号` = m.`旧编号` SET t.`文档编号` = m.`新编号`;
UPDATE `实体识别记录` t JOIN `_编号对照` m ON t.`文档编号` = m.`旧编号` SET t.`文档编号` = m.`新编号`;
UPDATE `情感分析记录` t JOIN `_编号对照` m ON t.`文档编号` = m.`旧编号` SET t.`文档编号` = m.`新编号`;
UPDATE `摘要记录` t JOIN `_编号对照` m ON t.`文档编号` = m.`旧编号` SET t.`文档编号` = m.`新编号`;
UPDATE `文档分段` t JOIN `_编号对照` m ON t.`文档编号` = m.`旧编号` SET t.`文档编号` = m.`新编号`;
UPDATE `聚类结果项` t JOIN `_编号对照` m ON t.`文档编号` = m.`旧编号` SET t.`文档编号` = m.`新编号`;

-- 文档主键落到新编号
UPDATE `文档` d JOIN `_编号对照` m ON d.`编号` = m.`旧编号` + 100000 SET d.`编号` = m.`新编号`;

-- 自增从 504 接着走
ALTER TABLE `文档` AUTO_INCREMENT = 504;
DROP TABLE `_编号对照`;
