-- ---------------------------------------------------------------------------
-- amazon_data 增加 site / seller_sku_site，并把唯一键从 (asin, country)
-- 改为 (asin, seller_sku_site)
--
-- 背景：导入模板的「简称」列是账号简称（如 UQM=Sutinna墨西哥、LCU=Liccx美国），
--       末位字符才是国家代码。同一 ASIN 在同一国家下可能属于多个账号
--       （如 GM-PZG-YYG-2410210019811-FBA 同属 YYF/YYG/YYI/YYS 四个德国账号），
--       旧的 (asin, country) 唯一键会让这些行互相冲突。
--
-- 用法（必须指定库名）：
--   mysql -u root -p amazon < db/migrations/20261224_amazon_data_site.sql
--   若库名不是 amazon，改用：mysql -u root -p -e "SET @db='你的库名'; SOURCE ..."
--   简单起见：把下面 @db 的值改成实际库名即可。
--
-- 本脚本可重复执行。
-- ---------------------------------------------------------------------------

SET @db := 'amazon';

-- ---------- 1. 新增两列（列不存在时才加） ----------
SET @sql := IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = @db AND table_name = 'amazon_data' AND column_name = 'seller_sku_site') = 0,
    CONCAT('ALTER TABLE `', @db, '`.`amazon_data` ADD COLUMN `seller_sku_site` VARCHAR(200) DEFAULT NULL COMMENT ''seller_sku + site（账号简称），用于区分同一 SKU 的多账号记录'''),
    'DO 0'
);
PREPARE s1 FROM @sql; EXECUTE s1; DEALLOCATE PREPARE s1;

SET @sql := IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = @db AND table_name = 'amazon_data' AND column_name = 'site') = 0,
    CONCAT('ALTER TABLE `', @db, '`.`amazon_data` ADD COLUMN `site` VARCHAR(10) DEFAULT NULL COMMENT ''账号简称，取导入模板「简称」列，如 UQM/LCU'''),
    'DO 0'
);
PREPARE s2 FROM @sql; EXECUTE s2; DEALLOCATE PREPARE s2;

-- asin_site = asin + site，用于区分同一 ASIN 的多账号记录
SET @sql := IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = @db AND table_name = 'amazon_data' AND column_name = 'asin_site') = 0,
    CONCAT('ALTER TABLE `', @db, '`.`amazon_data` ADD COLUMN `asin_site` VARCHAR(100) DEFAULT NULL COMMENT ''asin + site（账号简称），用于区分同一 ASIN 的多账号记录'''),
    'DO 0'
);
PREPARE s2b FROM @sql; EXECUTE s2b; DEALLOCATE PREPARE s2b;

-- ---------- 2. 回填（已有 site 但缺合并列的行） ----------
SET @sql := CONCAT(
    'UPDATE `', @db, '`.`amazon_data`
     SET `seller_sku_site` = CONCAT(`seller_sku`, `site`)
     WHERE (`seller_sku_site` IS NULL OR `seller_sku_site` = '''')
       AND `site` IS NOT NULL AND `site` <> ''''
       AND `seller_sku` IS NOT NULL AND `seller_sku` <> ''''
       AND CHAR_LENGTH(CONCAT(`seller_sku`, `site`)) <= 200'
);
PREPARE s3 FROM @sql; EXECUTE s3; DEALLOCATE PREPARE s3;

SET @sql := CONCAT(
    'UPDATE `', @db, '`.`amazon_data`
     SET `asin_site` = CONCAT(`asin`, `site`)
     WHERE (`asin_site` IS NULL OR `asin_site` = '''')
       AND `site` IS NOT NULL AND `site` <> ''''
       AND `asin` IS NOT NULL AND `asin` <> ''''
       AND CHAR_LENGTH(CONCAT(`asin`, `site`)) <= 100'
);
PREPARE s3b FROM @sql; EXECUTE s3b; DEALLOCATE PREPARE s3b;

-- ---------- 3. 删掉旧的 (asin, country) 唯一键 ----------
SET @sql := IF(
    (SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = @db AND table_name = 'amazon_data' AND index_name = 'uk_asin_country') > 0,
    CONCAT('ALTER TABLE `', @db, '`.`amazon_data` DROP INDEX `uk_asin_country`'),
    'DO 0'
);
PREPARE s4 FROM @sql; EXECUTE s4; DEALLOCATE PREPARE s4;

-- ---------- 4. 建立新的 (asin, seller_sku_site) 唯一键 ----------
-- seller_sku_site 允许 NULL，MySQL 允许多个 NULL 并存，不影响历史数据
SET @sql := IF(
    (SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = @db AND table_name = 'amazon_data' AND index_name = 'uk_asin_sku_site') = 0,
    CONCAT('ALTER TABLE `', @db, '`.`amazon_data` ADD UNIQUE KEY `uk_asin_sku_site` (`asin`, `seller_sku_site`)'),
    'DO 0'
);
PREPARE s5 FROM @sql; EXECUTE s5; DEALLOCATE PREPARE s5;

SET @sql := IF(
    (SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = @db AND table_name = 'amazon_data' AND index_name = 'idx_seller_sku_site') = 0,
    CONCAT('ALTER TABLE `', @db, '`.`amazon_data` ADD INDEX `idx_seller_sku_site` (`seller_sku_site`)'),
    'DO 0'
);
PREPARE s6 FROM @sql; EXECUTE s6; DEALLOCATE PREPARE s6;

SET @sql := IF(
    (SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = @db AND table_name = 'amazon_data' AND index_name = 'idx_asin_site') = 0,
    CONCAT('ALTER TABLE `', @db, '`.`amazon_data` ADD INDEX `idx_asin_site` (`asin_site`)'),
    'DO 0'
);
PREPARE s7 FROM @sql; EXECUTE s7; DEALLOCATE PREPARE s7;
