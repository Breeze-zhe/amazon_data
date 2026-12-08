-- Amazon 数据平台初始化脚本（MySQL 8.0+）
-- 执行：mysql -u root -p < db/schema.sql

CREATE DATABASE IF NOT EXISTS `amazon_data`
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_general_ci;

USE `amazon_data`;

CREATE TABLE IF NOT EXISTS `amz_product`
(
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    `asin`         VARCHAR(10)     NOT NULL COMMENT 'Amazon 标准识别码',
    `title`        VARCHAR(500)    NOT NULL COMMENT '商品标题',
    `brand`        VARCHAR(100)             DEFAULT NULL COMMENT '品牌',
    `category`     VARCHAR(100)             DEFAULT NULL COMMENT '类目',
    `price`        DECIMAL(10, 2)           DEFAULT NULL COMMENT '售价（USD）',
    `rating`       DECIMAL(2, 1)            DEFAULT NULL COMMENT '评分 0-5',
    `review_count` INT                      DEFAULT 0 COMMENT '评论数',
    `seller`       VARCHAR(200)             DEFAULT NULL COMMENT '卖家',
    `bsr`          INT                      DEFAULT NULL COMMENT 'Best Sellers Rank',
    `created_at`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_asin` (`asin`),
    KEY `idx_category` (`category`),
    KEY `idx_price` (`price`),
    KEY `idx_rating` (`rating`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='Amazon 商品主数据';

-- 演示数据（虚构，仅用于跑通接口）
INSERT INTO `amz_product` (`asin`, `title`, `brand`, `category`, `price`, `rating`, `review_count`, `seller`, `bsr`)
VALUES ('B0DEMO0001', 'Wireless Noise Cancelling Earbuds, 40H Playtime, IPX5 Waterproof', 'NovaSound', 'Electronics', 59.99, 4.5,
        18234, 'NovaSound Official', 128),
       ('B0DEMO0002', 'Stainless Steel Insulated Water Bottle 32oz, Leak Proof', 'HydraPeak', 'Home & Kitchen', 24.95, 4.7,
        43120, 'HydraPeak Store', 45),
       ('B0DEMO0003', 'Ergonomic Office Chair with Lumbar Support, Mesh Back', 'SitWell', 'Home & Kitchen', 189.00, 4.3,
        5621, 'SitWell Direct', 892),
       ('B0DEMO0004', 'Portable Charger 20000mAh, 22.5W Fast Charging, Dual Output', 'VoltEdge', 'Electronics', 35.99, 4.4,
        21450, 'VoltEdge Tech', 210),
       ('B0DEMO0005', 'Adjustable Dumbbell Set 5-25 lbs, Quick-Change Weights', 'IronCore', 'Sports & Outdoors', 149.99,
        4.6, 3890, 'IronCore Fitness', 1340),
       ('B0DEMO0006', 'LED Desk Lamp with Wireless Charging, 3 Color Modes', 'Lumio', 'Home & Kitchen', 39.99, 4.2, 9870,
        'Lumio Home', 640),
       ('B0DEMO0007', 'Resistance Bands Set of 5, Non-Slip Handles, Carry Bag', 'FlexFit', 'Sports & Outdoors', 19.99, 4.8,
        67210, 'FlexFit Gear', 38),
       ('B0DEMO0008', 'Bluetooth Mechanical Keyboard 75%, Hot-Swappable, RGB', 'KeyForge', 'Electronics', 89.00, 4.5, 4210,
        'KeyForge Labs', 1520)
ON DUPLICATE KEY UPDATE `title` = VALUES(`title`);
