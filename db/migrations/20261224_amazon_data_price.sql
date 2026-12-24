-- ---------------------------------------------------------------------------
-- amazon_data 增加 price（价格）字段
--
-- 背景：导入模板「运营链接-模板（全）.xlsx」新增了「价格」列，
--       基本信息导入（上传 Excel / 连接信息刷新）需要同步新增或更新该字段。
--
-- 用法（必须指定库名）：
--   mysql -u root -p amazon < db/migrations/20261224_amazon_data_price.sql
--   本脚本可重复执行（列已存在时跳过）。
-- ---------------------------------------------------------------------------

SET @db := 'amazon';

SET @sql := IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = @db AND table_name = 'amazon_data' AND column_name = 'price') = 0,
    CONCAT('ALTER TABLE `', @db, '`.`amazon_data` ADD COLUMN `price` DECIMAL(10,2) DEFAULT NULL COMMENT ''价格，取导入模板「价格」列'' AFTER `site`'),
    'DO 0'
);
PREPARE s1 FROM @sql; EXECUTE s1; DEALLOCATE PREPARE s1;
