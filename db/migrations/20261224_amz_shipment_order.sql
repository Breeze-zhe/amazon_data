-- ---------------------------------------------------------------------------
-- 发运单信息表 amz_shipment_order
--
-- 用途：保存「sku 维度」导出文件中指定的字段（黄色标注列 + 列表展示所需列）。
-- 入库规则：
--   1. 按「基本信息表 amazon_data.seller_sku_site」与「sku 维度.seller_sku + 账号简称」
--      匹配，匹配不上的行不入库；
--   2. 同一次导入为全量覆盖（先清空再写入），重复导入同一文件结果保持一致；
--   3. 产品名称不落库，列表查询时关联 amazon_data.name 取得。
--
-- 命名约定：数据库列 snake_case（英文 + 下划线），Java / 前端 camelCase。
-- 幂等：本脚本可重复执行（CREATE TABLE IF NOT EXISTS / DROP TABLE IF EXISTS）。
-- 执行：mysql -u root -p amazon < db/migrations/20261224_amz_shipment_order.sql
-- ---------------------------------------------------------------------------

SET @db := 'amazon';

-- ---------- 1. 新建 amz_shipment_order ----------
SET @sql := CONCAT('
CREATE TABLE IF NOT EXISTS `', @db, '`.`amz_shipment_order` (
    `id`                     BIGINT        NOT NULL AUTO_INCREMENT COMMENT ''主键id'',
    `site`                   VARCHAR(20)   DEFAULT NULL COMMENT ''账号简称（sku维度-账号简称）'',
    `account_id`             VARCHAR(40)   DEFAULT NULL COMMENT ''账号ID（sku维度-account_id）'',
    `shipment_batch_no`      VARCHAR(64)   DEFAULT NULL COMMENT ''发运批号（sku维度-发运批号）'',
    `platform_order_no`      VARCHAR(64)   DEFAULT NULL COMMENT ''平台订单号，即 FBA 货件号（sku维度-平台订单号）'',
    `platform_order_status`  VARCHAR(32)   DEFAULT NULL COMMENT ''平台订单号状态，如 WORKING/SHIPPED/CLOSED（sku维度-平台订单号状态）'',
    `logistics_type`         VARCHAR(32)   DEFAULT NULL COMMENT ''物流类型，如 海运散货/空运/陆运/WCPS（sku维度-物流类型）'',
    `shipment_no`            VARCHAR(64)   DEFAULT NULL COMMENT ''发运单号（sku维度-发运单号）'',
    `logistics_method`       VARCHAR(255)  DEFAULT NULL COMMENT ''物流方式，如 YM186-UPS_GROUND_美东UPS（sku维度-物流方式）'',
    `shipping_warehouse`     VARCHAR(128)  DEFAULT NULL COMMENT ''发货仓库（sku维度-发货仓库）'',
    `arrival_warehouse`      VARCHAR(64)   DEFAULT NULL COMMENT ''到货仓库，即 FBA 仓库代码，如 LGB8（sku维度-到货仓库）'',
    `arrival_warehouse_name` VARCHAR(128)  DEFAULT NULL COMMENT ''到货仓库名称（sku维度-到货仓库名称）'',
    `tracking_no`            VARCHAR(1000) DEFAULT NULL COMMENT ''物流单号，多个以逗号分隔（sku维度-物流单号）'',
    `seller_sku`             VARCHAR(100)  DEFAULT NULL COMMENT ''SellerSKU，入库时与 site 拼接匹配基本信息表 seller_sku_site（sku维度-seller_sku）'',
    `quantity`               INT           DEFAULT NULL COMMENT ''数量，取「实际发运数量」（sku维度-实际发运数量）'',
    `shipment_status`        VARCHAR(64)   DEFAULT NULL COMMENT ''状态，取「发运单状态」，如 平台仓全部上架/已作废（sku维度-发运单状态）'',
    `shipment_date`          DATE          DEFAULT NULL COMMENT ''发运日，取「发运单号生成时间」的日期部分（sku维度-发运单号生成时间）'',
    `arrival_date`           DATE          DEFAULT NULL COMMENT ''到货日，取「初始配送时段」的开始日期（sku维度-初始配送时段）'',
    `listing_time`           DATETIME      DEFAULT NULL COMMENT ''上架完成时间（sku维度-上架完成时间）'',
    `source_create_time`     DATETIME      DEFAULT NULL COMMENT ''源数据创建时间（sku维度-创建时间）'',
    `source_update_time`     DATETIME      DEFAULT NULL COMMENT ''源数据更新时间（sku维度-更新时间）'',
    `created_at`             DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''入库时间'',
    `updated_at`             DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间'',
    PRIMARY KEY (`id`),
    KEY `idx_shipment_no` (`shipment_no`),
    KEY `idx_seller_sku` (`seller_sku`),
    KEY `idx_shipment_status` (`shipment_status`),
    KEY `idx_shipment_date` (`shipment_date`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT = ''发运单信息表（sku维度过滤入库）''');
PREPARE s1 FROM @sql; EXECUTE s1; DEALLOCATE PREPARE s1;

-- ---------- 2. 废弃早期骨架表 shipment_order（已被 amz_shipment_order 取代） ----------
SET @sql := IF(
    (SELECT COUNT(*) FROM information_schema.tables
     WHERE table_schema = @db AND table_name = 'shipment_order') > 0,
    CONCAT('DROP TABLE `', @db, '`.`shipment_order`'),
    'DO 0'
);
PREPARE s2 FROM @sql; EXECUTE s2; DEALLOCATE PREPARE s2;
