-- 产品订单数周环比 · 定时任务结果表（增长前十 / 下降前十）
-- 周标签按 ISO 周存储，形如 2026W52；由每日定时任务与订单导入后刷新写入，页面直接查表

USE `amazon`;

CREATE TABLE IF NOT EXISTS `amz_task_week_growth`
(
    `id`                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键id',
    `week_label`        VARCHAR(16)  NOT NULL COMMENT '统计周（ISO 周，如 2026W52）',
    `prev_week_label`   VARCHAR(16)  NOT NULL COMMENT '对比周（上一周）',
    `prev2_week_label`  VARCHAR(16)  NOT NULL COMMENT '上上周',
    `prev3_week_label`  VARCHAR(16)  NOT NULL COMMENT '上上上周',
    `rank_no`           INT          NOT NULL COMMENT '周环比增长排名（1-10）',
    `product_name`      VARCHAR(255) NOT NULL COMMENT '产品名（基本信息表 name）',
    `link`              VARCHAR(1000)         DEFAULT NULL COMMENT '产品链接（基本信息表 link）',
    `operation`         VARCHAR(64)           DEFAULT NULL COMMENT '运营（基本信息表 operation）',
    `cur_qty`           INT          NOT NULL DEFAULT 0 COMMENT '统计周销量',
    `prev_qty`          INT          NOT NULL DEFAULT 0 COMMENT '上一周销量',
    `prev2_qty`         INT          NOT NULL DEFAULT 0 COMMENT '上上周销量',
    `prev3_qty`         INT          NOT NULL DEFAULT 0 COMMENT '上上上周销量',
    `diff_qty`          INT          NOT NULL DEFAULT 0 COMMENT '周环比 = 统计周销量 - 上一周销量',
    `stat_date`         DATE         NOT NULL COMMENT '计算日期',
    `created_at`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '写入时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_week_growth_rank` (`week_label`, `prev_week_label`, `rank_no`),
    KEY `idx_week_growth_week` (`week_label`, `prev_week_label`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT = '产品订单数周环比·增长前十（定时任务写入，数据概览查询）';

CREATE TABLE IF NOT EXISTS `amz_task_week_decline`
(
    `id`                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键id',
    `week_label`        VARCHAR(16)  NOT NULL COMMENT '统计周（ISO 周，如 2026W52）',
    `prev_week_label`   VARCHAR(16)  NOT NULL COMMENT '对比周（上一周）',
    `prev2_week_label`  VARCHAR(16)  NOT NULL COMMENT '上上周',
    `prev3_week_label`  VARCHAR(16)  NOT NULL COMMENT '上上上周',
    `rank_no`           INT          NOT NULL COMMENT '周环比下降排名（1-10）',
    `product_name`      VARCHAR(255) NOT NULL COMMENT '产品名（基本信息表 name）',
    `link`              VARCHAR(1000)         DEFAULT NULL COMMENT '产品链接（基本信息表 link）',
    `operation`         VARCHAR(64)           DEFAULT NULL COMMENT '运营（基本信息表 operation）',
    `cur_qty`           INT          NOT NULL DEFAULT 0 COMMENT '统计周销量',
    `prev_qty`          INT          NOT NULL DEFAULT 0 COMMENT '上一周销量',
    `prev2_qty`         INT          NOT NULL DEFAULT 0 COMMENT '上上周销量',
    `prev3_qty`         INT          NOT NULL DEFAULT 0 COMMENT '上上上周销量',
    `diff_qty`          INT          NOT NULL DEFAULT 0 COMMENT '周环比 = 统计周销量 - 上一周销量',
    `stat_date`         DATE         NOT NULL COMMENT '计算日期',
    `created_at`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '写入时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_week_decline_rank` (`week_label`, `prev_week_label`, `rank_no`),
    KEY `idx_week_decline_week` (`week_label`, `prev_week_label`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT = '产品订单数周环比·下降前十（定时任务写入，数据概览查询）';
