-- ---------------------------------------------------------------------------
-- amz_ad_product_push 增加广告组合名称字段（portfolio_name）
--
-- 说明：商品推广表源文件包含「广告组合名称」列（如 No Portfolio、
--       B0D7F9CGJK-弯管器-未央），广告监控按产品分组后的「广告组明细」
--       弹窗需要展示广告组合，导入时取组内众数入库。
--
-- 幂等：列/索引已存在时跳过。
-- 执行：mysql -u root -p amazon < db/migrations/20261224_amz_ad_product_push_portfolio.sql
-- ---------------------------------------------------------------------------

SET @db := 'amazon';
SET @table := 'amz_ad_product_push';

SET @sql := IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = @db AND table_name = @table AND column_name = 'portfolio_name') = 0,
    'ALTER TABLE `amazon`.`amz_ad_product_push`
        ADD COLUMN `portfolio_name` VARCHAR(255) DEFAULT NULL COMMENT ''广告组合名称（商品推广表-广告组合名称，组内取众数）'' AFTER `account_short`',
    'DO 0'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql := IF(
    (SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = @db AND table_name = @table AND index_name = 'idx_ad_push_portfolio') = 0,
    'ALTER TABLE `amazon`.`amz_ad_product_push` ADD INDEX `idx_ad_push_portfolio` (`portfolio_name`)',
    'DO 0'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
