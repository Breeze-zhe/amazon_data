-- ---------------------------------------------------------------------------
-- 广告推广数据表 amz_ad_product_push
--
-- 用途：保存每周「商品推广表」文件夹（如 0BC-20261027.xlsx）导入后的广告组维度数据。
-- 入库规则：
--   1. 读取所选文件夹内全部 .xlsx / .xls（忽略 Excel 临时文件 ~$*.xlsx）；
--   2. 数据日期取「导入文件名中的 yyyyMMdd」（如 0BC-20261027.xlsx → 2026-10-27），
--      账号简称取文件名前缀（如 0BC）；
--   3. 按「数据日期 + 账号简称 + 广告组名称」分组：展示量/点击量/花费/7天总销售额/
--      7天总销售量求和，单次点击成本 (CPC) 取组内有点击记录的平均值；
--      货币/广告活动名称/国家/地区/广告SKU/广告ASIN 取组内出现次数最多的值；
--   4. 保存时每个分组一条数据；多次导入按「数据日期 + 账号简称」覆盖（先删后插），
--      历史日期数据保留。
--
-- 命名约定：数据库列 snake_case（英文 + 下划线），Java / 前端 camelCase。
-- 幂等：本脚本可重复执行（CREATE TABLE IF NOT EXISTS）。
-- 执行：mysql -u root -p amazon < db/migrations/20261224_amz_ad_product_push.sql
-- ---------------------------------------------------------------------------

SET @db := 'amazon';

SET @sql := CONCAT('
CREATE TABLE IF NOT EXISTS `', @db, '`.`amz_ad_product_push` (
    `id`              BIGINT        NOT NULL AUTO_INCREMENT COMMENT ''主键id'',
    `stat_date`       DATE          NOT NULL COMMENT ''数据日期，取导入文件名中的日期（0BC-20261027.xlsx → 2026-10-27）'',
    `account_short`   VARCHAR(32)   NOT NULL DEFAULT '''' COMMENT ''账号简称，取导入文件名前缀（0BC-20261027.xlsx → 0BC）'',
    `currency`        VARCHAR(16)   DEFAULT NULL COMMENT ''货币（商品推广表-货币）'',
    `campaign_name`   VARCHAR(255)  DEFAULT NULL COMMENT ''广告活动名称（商品推广表-广告活动名称，组内取众数）'',
    `ad_group_name`   VARCHAR(255)  NOT NULL COMMENT ''广告组名称（商品推广表-广告组名称，导入分组键）'',
    `country`         VARCHAR(64)   DEFAULT NULL COMMENT ''国家/地区（商品推广表-国家/地区，组内取众数）'',
    `ad_sku`          VARCHAR(500)  DEFAULT NULL COMMENT ''广告SKU（商品推广表-广告SKU，组内取众数）'',
    `ad_asin`         VARCHAR(32)   DEFAULT NULL COMMENT ''广告ASIN（商品推广表-广告ASIN，组内取众数）'',
    `impressions`     BIGINT        NOT NULL DEFAULT 0 COMMENT ''展示量（组内求和）'',
    `clicks`          BIGINT        NOT NULL DEFAULT 0 COMMENT ''点击量（组内求和）'',
    `cpc`             DECIMAL(12,4) DEFAULT NULL COMMENT ''单次点击成本 (CPC)，组内有点击记录的平均值'',
    `spend`           DECIMAL(14,4) NOT NULL DEFAULT 0 COMMENT ''花费（组内求和）'',
    `sales_7d`        DECIMAL(14,4) NOT NULL DEFAULT 0 COMMENT ''7天总销售额（组内求和）'',
    `units_7d`        INT           NOT NULL DEFAULT 0 COMMENT ''7天总销售量(#)（组内求和）'',
    `acos`            DECIMAL(14,6) DEFAULT NULL COMMENT ''ACOS = 花费 / 7天总销售额（分组求和后计算，小数形式）'',
    `cvr`             DECIMAL(12,6) DEFAULT NULL COMMENT ''CVR = 7天总销售量 / 点击量（分组求和后计算，小数形式）'',
    `ctr`             DECIMAL(12,6) DEFAULT NULL COMMENT ''CTR = 点击量 / 展示量（分组求和后计算，小数形式）'',
    `tacos`           DECIMAL(14,6) DEFAULT NULL COMMENT ''TACOS，总广告投入产出比，导入时先留空，后续业务写入'',
    `source_file`     VARCHAR(255)  DEFAULT NULL COMMENT ''来源文件名（如 0BC-20261027.xlsx）'',
    `created_at`      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''入库时间'',
    `updated_at`      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间'',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_ad_push_date_account_group` (`stat_date`, `account_short`, `ad_group_name`),
    KEY `idx_ad_push_campaign` (`campaign_name`),
    KEY `idx_ad_push_sku` (`ad_sku`),
    KEY `idx_ad_push_country` (`country`),
    KEY `idx_ad_push_date` (`stat_date`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT = ''广告推广数据表（商品推广表按日期+账号+广告组聚合）''');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
