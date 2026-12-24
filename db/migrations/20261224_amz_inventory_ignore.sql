-- 库存分析：忽略的 SKU（按 seller_sku_site 忽略，不再出现在断货预测列表中）
CREATE TABLE IF NOT EXISTS `amz_inventory_ignore` (
    `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键id',
    `seller_sku_site` VARCHAR(200) NOT NULL COMMENT 'Seller SKU + 站点简称（对应 amz_inventory_data.seller_sku_site）',
    `created_by`      VARCHAR(64)  DEFAULT NULL COMMENT '操作人账号',
    `created_at`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '忽略时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_inventory_ignore_sku_site` (`seller_sku_site`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT = '库存分析忽略列表（忽略的 SKU 不参与断货预测展示）';
