-- ---------------------------------------------------------------------------
-- 订单表改为逐条存储：去掉 (account, asin_country, order_day) 唯一键
--
-- 背景：原唯一键要求「一个账号 + 一个 ASIN + 一天」只能有一条记录，
--       早期导入时按此键分组聚合、把多条订单合并成一条（状态合并为 Mixed）。
--       改为逐条入库后，同一天同一 ASIN 会有多行，唯一键会导致插入冲突。
--
-- 幂等性保障：导入时先按 (account, order_day) 删除该范围旧数据再插入，
--             不依赖数据库唯一约束。
--
-- 本脚本可重复执行（先判断索引是否存在）。
-- 执行：mysql -u root -p amazon < db/migrations/20261223_order_drop_unique.sql
-- ---------------------------------------------------------------------------

USE `amazon`;

SET @idx_exists := (
    SELECT COUNT(*) FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'amz_order_asin_day'
      AND index_name = 'uq_order_account_asin_country_day'
);

SET @sql := IF(@idx_exists > 0,
    'ALTER TABLE `amz_order_asin_day` DROP INDEX `uq_order_account_asin_country_day`',
    'SELECT ''index uq_order_account_asin_country_day not present, skip'' AS msg');

PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 补一个便于按 账号+日期 删除与查询的普通索引（若不存在）
SET @idx2_exists := (
    SELECT COUNT(*) FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'amz_order_asin_day'
      AND index_name = 'idx_account_day'
);

SET @sql2 := IF(@idx2_exists = 0,
    'ALTER TABLE `amz_order_asin_day` ADD INDEX `idx_account_day` (`account`, `order_day`)',
    'SELECT ''index idx_account_day exists, skip'' AS msg');

PREPARE stmt2 FROM @sql2;
EXECUTE stmt2;
DEALLOCATE PREPARE stmt2;
