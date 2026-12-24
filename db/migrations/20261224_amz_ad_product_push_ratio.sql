-- ---------------------------------------------------------------------------
-- amz_ad_product_push 增加比率字段：ACOS / CVR / CTR / TACOS
--
-- 说明：
--   1. ACOS = 花费 / 7天总销售额（分组求和后计算）；
--   2. CVR  = 7天总销售量 / 点击量（分组求和后计算）；
--   3. CTR  = 点击量 / 展示量（分组求和后计算）；
--   4. TACOS 由后续业务写入，导入时先留空（NULL）；
--   5. 三个比率均存小数形式（0.0096 表示 0.96%），分母为 0 时为 NULL。
--
-- 幂等：列已存在时跳过（先查 information_schema 再 ALTER）。
-- 执行：mysql -u root -p amazon < db/migrations/20261224_amz_ad_product_push_ratio.sql
-- ---------------------------------------------------------------------------

SET @db := 'amazon';
SET @table := 'amz_ad_product_push';

SET @sql := IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = @db AND table_name = @table AND column_name = 'acos') = 0,
    'ALTER TABLE `amazon`.`amz_ad_product_push`
        ADD COLUMN `acos` DECIMAL(14,6) DEFAULT NULL COMMENT ''ACOS = 花费 / 7天总销售额（分组求和后计算，小数形式）'' AFTER `units_7d`',
    'DO 0'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql := IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = @db AND table_name = @table AND column_name = 'cvr') = 0,
    'ALTER TABLE `amazon`.`amz_ad_product_push`
        ADD COLUMN `cvr` DECIMAL(12,6) DEFAULT NULL COMMENT ''CVR = 7天总销售量 / 点击量（分组求和后计算，小数形式）'' AFTER `acos`',
    'DO 0'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql := IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = @db AND table_name = @table AND column_name = 'ctr') = 0,
    'ALTER TABLE `amazon`.`amz_ad_product_push`
        ADD COLUMN `ctr` DECIMAL(12,6) DEFAULT NULL COMMENT ''CTR = 点击量 / 展示量（分组求和后计算，小数形式）'' AFTER `cvr`',
    'DO 0'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql := IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = @db AND table_name = @table AND column_name = 'tacos') = 0,
    'ALTER TABLE `amazon`.`amz_ad_product_push`
        ADD COLUMN `tacos` DECIMAL(14,6) DEFAULT NULL COMMENT ''TACOS，总广告投入产出比，导入时先留空，后续业务写入'' AFTER `ctr`',
    'DO 0'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
