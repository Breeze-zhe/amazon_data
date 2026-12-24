-- ---------------------------------------------------------------------------
-- stock_data 扩展：支持「按周 × 指标」矩阵看板
--
-- 背景：源文件「成都第二梯队备货需求_YYMMDD.xlsx」每周一份，Sheet1 是主表
--       （Sheet2 为 Sheet1 的子集，导入时只读 Sheet1）。
--       需要在同一张表里累积多周数据，因此新增周次标识与明细指标列。
--
-- 命名约定：数据库列 snake_case，Java/TS 代码 camelCase。
--
-- 本脚本可重复执行（新增列前先判断是否已存在）。
-- 执行：mysql -u root -p amazon < db/migrations/20261223_stock_week_matrix.sql
-- ---------------------------------------------------------------------------

USE `amazon`;

DROP PROCEDURE IF EXISTS `sp_stock_add_column`;

DELIMITER $$
CREATE PROCEDURE `sp_stock_add_column`(IN p_column VARCHAR(64), IN p_definition VARCHAR(255))
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'stock_data'
          AND column_name = p_column
    ) THEN
        SET @ddl := CONCAT('ALTER TABLE `stock_data` ADD COLUMN `', p_column, '` ', p_definition);
        PREPARE stmt FROM @ddl;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END$$
DELIMITER ;

-- ---------- 周次标识 ----------
CALL sp_stock_add_column('stock_year', 'SMALLINT DEFAULT NULL COMMENT ''备货年份''');
CALL sp_stock_add_column('stock_week', 'TINYINT UNSIGNED DEFAULT NULL COMMENT ''ISO 周次 1-53''');
CALL sp_stock_add_column('week_label', 'VARCHAR(10) DEFAULT NULL COMMENT ''周次标签，如 2026W51''');
CALL sp_stock_add_column('source_file', 'VARCHAR(255) DEFAULT NULL COMMENT ''来源文件名''');

-- ---------- SKU 属性 ----------
CALL sp_stock_add_column('site', 'VARCHAR(10) DEFAULT NULL COMMENT ''站点代码 us/ca/eu...''');
CALL sp_stock_add_column('group_name', 'VARCHAR(50) DEFAULT NULL COMMENT ''小组''');
CALL sp_stock_add_column('account_name', 'VARCHAR(100) DEFAULT NULL COMMENT ''账号全称''');
CALL sp_stock_add_column('account', 'VARCHAR(32) DEFAULT NULL COMMENT ''账号''');
CALL sp_stock_add_column('account_id', 'VARCHAR(50) DEFAULT NULL COMMENT ''账号ID''');
CALL sp_stock_add_column('salesperson', 'VARCHAR(50) DEFAULT NULL COMMENT ''销售''');
CALL sp_stock_add_column('fnsku', 'VARCHAR(50) DEFAULT NULL COMMENT ''FNSKU''');
CALL sp_stock_add_column('erp_sku', 'VARCHAR(100) DEFAULT NULL COMMENT ''ERP SKU''');
CALL sp_stock_add_column('product_type', 'VARCHAR(20) DEFAULT NULL COMMENT ''新品/老品''');
CALL sp_stock_add_column('site_category', 'VARCHAR(50) DEFAULT NULL COMMENT ''站点分类 北美/欧洲''');
CALL sp_stock_add_column('mark', 'VARCHAR(500) DEFAULT NULL COMMENT ''标识''');
CALL sp_stock_add_column('product_attr', 'VARCHAR(50) DEFAULT NULL COMMENT ''产品属性 敏感/普货''');
CALL sp_stock_add_column('fba_size_catalog', 'VARCHAR(50) DEFAULT NULL COMMENT ''尺寸分段 标准/大件''');
CALL sp_stock_add_column('capacity_level', 'VARCHAR(10) DEFAULT NULL COMMENT ''库容等级''');

-- ---------- 销量与天数 ----------
CALL sp_stock_add_column('weighted_sales', 'DECIMAL(16,6) DEFAULT NULL COMMENT ''加权销量''');
CALL sp_stock_add_column('support_days', 'DECIMAL(16,6) DEFAULT NULL COMMENT ''可支撑天数''');
CALL sp_stock_add_column('sellable_days', 'DECIMAL(16,6) DEFAULT NULL COMMENT ''可售卖天数''');
CALL sp_stock_add_column('predicted_daily_sales', 'DECIMAL(16,6) DEFAULT NULL COMMENT ''销售预判加权日均销量''');
CALL sp_stock_add_column('predicted_support_days', 'DECIMAL(16,6) DEFAULT NULL COMMENT ''销售预判可支撑天数''');
CALL sp_stock_add_column('avg_lead_time', 'DECIMAL(10,2) DEFAULT NULL COMMENT ''交期均值''');
CALL sp_stock_add_column('first_leg_method', 'VARCHAR(30) DEFAULT NULL COMMENT ''头程配送方式''');

-- ---------- 备货建议 ----------
CALL sp_stock_add_column('stock_quantity', 'INT DEFAULT NULL COMMENT ''销售建议备货数量''');
CALL sp_stock_add_column('other_quantity', 'INT DEFAULT NULL COMMENT ''销售建议其他运输方式数量''');
CALL sp_stock_add_column('sales_judge_operation', 'VARCHAR(10) DEFAULT NULL COMMENT ''销售判断是否运营''');
CALL sp_stock_add_column('adjusted_support_days', 'DECIMAL(16,6) DEFAULT NULL COMMENT ''调整后备货预计可支撑天数''');

-- ---------- 包装信息 ----------
CALL sp_stock_add_column('gross_weight', 'DECIMAL(10,3) DEFAULT NULL COMMENT ''毛重 kg''');
CALL sp_stock_add_column('dimensions', 'VARCHAR(100) DEFAULT NULL COMMENT ''单品尺寸''');
CALL sp_stock_add_column('box_quantity', 'INT DEFAULT NULL COMMENT ''装箱数量''');
CALL sp_stock_add_column('box_dimensions', 'VARCHAR(100) DEFAULT NULL COMMENT ''装箱尺寸''');
CALL sp_stock_add_column('box_weight', 'DECIMAL(10,3) DEFAULT NULL COMMENT ''整箱重量''');
CALL sp_stock_add_column('min_order_quantity', 'INT DEFAULT NULL COMMENT ''最小起订量''');
CALL sp_stock_add_column('supply_status', 'VARCHAR(20) DEFAULT NULL COMMENT ''货源状态''');
CALL sp_stock_add_column('is_operation', 'VARCHAR(10) DEFAULT NULL COMMENT ''是否运营''');
CALL sp_stock_add_column('peak_months', 'VARCHAR(50) DEFAULT NULL COMMENT ''旺季月份''');

-- ---------- 展示状态 ----------
CALL sp_stock_add_column('stock_status', 'VARCHAR(20) DEFAULT NULL COMMENT ''当前状态 调查中/待建单/已送达/已到货''');
CALL sp_stock_add_column('status_days', 'INT DEFAULT NULL COMMENT ''状态停留天数''');

-- ---------- 字段容量调整 ----------
-- product_name 原为 VARCHAR(50)，源表品名普遍超过 50 字
ALTER TABLE `stock_data` MODIFY COLUMN `product_name` VARCHAR(255) DEFAULT NULL COMMENT '产品名';

-- ---------- 索引与唯一约束 ----------
-- 同一周同一 SKU 只应有一条；重复导入时先删后插，靠此约束兜底防脏数据
DROP PROCEDURE IF EXISTS `sp_stock_add_index`;

DELIMITER $$
CREATE PROCEDURE `sp_stock_add_index`(IN p_name VARCHAR(64), IN p_ddl VARCHAR(255))
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.statistics
        WHERE table_schema = DATABASE()
          AND table_name = 'stock_data'
          AND index_name = p_name
    ) THEN
        SET @ddl2 := p_ddl;
        PREPARE stmt2 FROM @ddl2;
        EXECUTE stmt2;
        DEALLOCATE PREPARE stmt2;
    END IF;
END$$
DELIMITER ;

CALL sp_stock_add_index('idx_week_label', 'ALTER TABLE `stock_data` ADD INDEX `idx_week_label` (`week_label`)');

DROP PROCEDURE `sp_stock_add_column`;
DROP PROCEDURE `sp_stock_add_index`;
