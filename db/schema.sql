-- Amazon 数据平台初始化脚本（MySQL 8.0+）
-- 默认库名 amazon（旧系统数据所在）；如需另建库，改下面的库名，并用 DB_URL 指向它。
-- 执行：mysql -u root -p < db/schema.sql
-- 本脚本可重复执行：建表用 IF NOT EXISTS，种子数据用 INSERT IGNORE / NOT EXISTS。

CREATE DATABASE IF NOT EXISTS `amazon`
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_general_ci;

USE `amazon`;

-- ---------------------------------------------------------------------------
-- 1. 商品主表（基本信息）：运营链接-模板（全）.xlsx 同步的目标表
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `amazon_data`
(
    `id`               BIGINT       NOT NULL AUTO_INCREMENT,
    `name`             VARCHAR(255)          DEFAULT NULL COMMENT '产品名称',
    `asin`             VARCHAR(20)           DEFAULT NULL,
    `seller_sku`       VARCHAR(50)           DEFAULT NULL,
    `country`          VARCHAR(20)           DEFAULT NULL COMMENT '国家简称',
    `country_name`     VARCHAR(50)           DEFAULT NULL COMMENT '国家名称',
    `title`            VARCHAR(100)          DEFAULT NULL COMMENT '标题',
    `point`            VARCHAR(100)          DEFAULT NULL COMMENT '五点是否更新',
    `senior_a`         VARCHAR(100)          DEFAULT NULL COMMENT 'A+',
    `group`            VARCHAR(20)           DEFAULT NULL COMMENT '小组',
    `select_date`      DATE                  DEFAULT NULL COMMENT '选取时间',
    `obsolete_date`    DATE                  DEFAULT NULL COMMENT '淘汰日期',
    `status`           TINYINT               DEFAULT 1 COMMENT '状态（0-淘汰，1-正常，2-异常）',
    `remark`           VARCHAR(255)          DEFAULT NULL COMMENT '备注',
    `deal`             VARCHAR(100)          DEFAULT NULL,
    `deal_date`        VARCHAR(100)          DEFAULT NULL,
    `deal_end_date`    VARCHAR(100)          DEFAULT NULL,
    `asin_country`     VARCHAR(255)          DEFAULT NULL COMMENT 'asin+国家',
    `link`             VARCHAR(1000)         DEFAULT NULL COMMENT '链接',
    `picture`          VARCHAR(500)          DEFAULT NULL,
    `stock_remark`     VARCHAR(1000)         DEFAULT NULL COMMENT '库存备注',
    `operation`        VARCHAR(10)           DEFAULT NULL COMMENT '运营',
    `product_status`   INT                   DEFAULT NULL COMMENT '产品状态',
    `inventory_status` INT                   DEFAULT NULL COMMENT '库存状态',
    `ad_status`        INT                   DEFAULT NULL COMMENT '广告状态',
    `promotion_status` INT                   DEFAULT NULL COMMENT '促销状态',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_asin_country` (`asin`, `country`),
    KEY `idx_status` (`status`),
    KEY `idx_asin_country` (`asin_country`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='亚马逊产品链接主表';

-- ---------------------------------------------------------------------------
-- 2. 标签组 / 标签（基础设置）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `amz_tag_group`
(
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `group_name`   VARCHAR(64)  NOT NULL COMMENT '组名称，如「产品状态」',
    `sort_no`      INT          NOT NULL DEFAULT 100 COMMENT '排序，小的在前',
    `status`       TINYINT      NOT NULL DEFAULT 1 COMMENT '1=启用 0=停用',
    `remark`       VARCHAR(255)          DEFAULT NULL COMMENT '组说明',
    `create_time`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_group_name` (`group_name`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='标签组';

CREATE TABLE IF NOT EXISTS `amz_tag`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `group_id`    BIGINT UNSIGNED NOT NULL COMMENT '所属标签组',
    `tag_name`    VARCHAR(64)  NOT NULL COMMENT '标签名',
    `color`       VARCHAR(50)  NOT NULL DEFAULT '#4C7CF3' COMMENT '标签颜色，RGB(r,g,b) 或 #RRGGBB',
    `sort_no`     INT          NOT NULL DEFAULT 100,
    `status`      TINYINT      NOT NULL DEFAULT 1 COMMENT '1=启用 0=停用（只停用，不删除）',
    `operation`   VARCHAR(64)           DEFAULT NULL COMMENT '所属运营（登录用户名），空=全局标签',
    `remark`      VARCHAR(255)          DEFAULT NULL,
    `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_group_tag_name` (`group_id`, `tag_name`),
    KEY `idx_group` (`group_id`, `status`, `sort_no`),
    KEY `idx_tag_operation` (`operation`),
    CONSTRAINT `fk_tag_group` FOREIGN KEY (`group_id`) REFERENCES `amz_tag_group` (`id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='标签';

-- ---------------------------------------------------------------------------
-- 3. 日数据（asin_day_data）：由外部采集任务写入，本项目只做只读展示
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `asin_day_data`
(
    `id`                INT          NOT NULL AUTO_INCREMENT COMMENT '自增id',
    `data_id`           BIGINT                DEFAULT NULL COMMENT 'amazon_data.id',
    `asin_country`      VARCHAR(50)           DEFAULT NULL COMMENT '辅助列',
    `buy_box`           TINYINT               DEFAULT NULL COMMENT '是否有购物车(0-否，1-是)',
    `star`              VARCHAR(10)           DEFAULT NULL COMMENT '星级',
    `price`             VARCHAR(50)           DEFAULT NULL COMMENT '价格（根据国家）',
    `reviews`           VARCHAR(20)           DEFAULT NULL COMMENT '评论数',
    `bsr`               VARCHAR(10)           DEFAULT NULL COMMENT 'bsr排名',
    `inventory`         VARCHAR(20)           DEFAULT NULL COMMENT '库存',
    `count_day`         DATE                  DEFAULT NULL COMMENT '统计时间',
    `name`              VARCHAR(20)           DEFAULT NULL COMMENT '产品名称',
    `follow_label`      VARCHAR(100)          DEFAULT NULL COMMENT '跟进标签',
    `follow_sale`       VARCHAR(20)           DEFAULT NULL COMMENT '跟卖数量',
    `re_pull`           INT                   DEFAULT NULL COMMENT '重新拉取(0-否，1是)',
    `pull_fail_reanson` VARCHAR(2000)         DEFAULT NULL COMMENT '拉取失败的原因',
    `deal`              MEDIUMTEXT,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uniq_data_day` (`data_id`, `count_day`),
    KEY `idx_day` (`count_day`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='链接每天数据';

-- ---------------------------------------------------------------------------
-- 4. 库存跟进
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `stock_data`
(
    `id`                  BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键id',
    `data_id`             VARCHAR(100)      DEFAULT NULL COMMENT '关联 amazon_data.id',
    `product_name`        VARCHAR(50)       DEFAULT NULL COMMENT '产品名',
    `stock_date`          DATE              DEFAULT NULL COMMENT '备货日期',
    `available_inventory` INT               DEFAULT NULL COMMENT '可用库存',
    `in_transit`          INT               DEFAULT NULL COMMENT '在途数量',
    `pending_order`       INT               DEFAULT NULL COMMENT '待建单数量',
    `adjustment_amount`   INT               DEFAULT NULL COMMENT '调整量',
    `overdue_reassignment` INT              DEFAULT NULL COMMENT '超期改派',
    `stocking_method`     VARCHAR(10)       DEFAULT NULL COMMENT '本次备货方式',
    `sea_quantity`        INT               DEFAULT NULL COMMENT '海运数量',
    `air_quantity`        INT               DEFAULT NULL COMMENT '空运数量',
    `asin`                VARCHAR(20)       DEFAULT NULL COMMENT 'asin',
    `seller_sku`          VARCHAR(500)      DEFAULT NULL,
    `asin_country`        VARCHAR(50)       DEFAULT NULL COMMENT '辅助列',
    PRIMARY KEY (`id`),
    KEY `idx_stock_date` (`stock_date`),
    KEY `idx_data_id` (`data_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='备货跟进表';

-- ---------------------------------------------------------------------------
-- 4. 待办事项
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `todo_list`
(
    `id`          BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键id',
    `create_date` DATE            DEFAULT NULL COMMENT '创建时间',
    `content`     VARCHAR(500)    DEFAULT NULL COMMENT '内容',
    `status`      TINYINT         DEFAULT NULL COMMENT '1-完成，0-未完成',
    `end_date`    DATE            DEFAULT NULL COMMENT '最晚完成时间',
    `important`   TINYINT         DEFAULT NULL COMMENT '重要程度（1-低 2-普通 3-中 4-高 5-紧急）',
    `remark`      VARCHAR(1000)   DEFAULT NULL COMMENT '备注',
    PRIMARY KEY (`id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='待办事项';

-- ---------------------------------------------------------------------------
-- 5. 订单（按 账号 + ASIN+国家 + 下单日 唯一）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `amz_order_asin_day`
(
    `id`               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '自增主键',
    `account`          VARCHAR(32)  NOT NULL COMMENT '账号',
    `asin`             VARCHAR(20)  NOT NULL COMMENT 'ASIN',
    `asin_site`        VARCHAR(64)           DEFAULT NULL COMMENT 'ASIN+站点，对应 Excel 公式 CONCAT(ASIN,账号)',
    `country`          VARCHAR(100)          DEFAULT NULL COMMENT '国家',
    `product_name`     VARCHAR(255)          DEFAULT NULL COMMENT '中文名',
    `asin_country`     VARCHAR(512)          DEFAULT NULL COMMENT '辅助列，对应 Excel 公式 ASIN&国家',
    `order_day`        DATE         NOT NULL COMMENT '下单时间',
    `package_count`    INT UNSIGNED NOT NULL DEFAULT 1 COMMENT '包裹数量',
    `sku_count`        INT UNSIGNED NOT NULL DEFAULT 1 COMMENT 'sku数量',
    `order_status`     VARCHAR(32)  NOT NULL DEFAULT 'Pending' COMMENT '平台订单状态',
    `total_amount_cny` DECIMAL(12, 2) NOT NULL DEFAULT 0.00 COMMENT '订单总金额(元)',
    `create_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_order_account_asin_country_day` (`account`, `asin_country`, `order_day`),
    KEY `idx_asin` (`asin`),
    KEY `idx_order_time` (`order_day`),
    KEY `idx_order_status` (`order_status`),
    KEY `idx_account_asin` (`account`, `asin`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='订单上传模板表';

-- ---------------------------------------------------------------------------
-- 6. 商品操作日志
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `amz_product_operation_log`
(
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '自增主键',
    `asin`         VARCHAR(20)  NOT NULL COMMENT 'ASIN',
    `asin_country` VARCHAR(100) NOT NULL COMMENT 'ASIN+国家',
    `tag_id`       BIGINT UNSIGNED NOT NULL COMMENT '操作类型标签ID',
    `remark`       TEXT         NOT NULL COMMENT '备注',
    `product_info` VARCHAR(200) NOT NULL COMMENT '产品信息(JSON)',
    `create_time`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `operate_date` DATE         NOT NULL COMMENT '操作日期',
    PRIMARY KEY (`id`),
    KEY `idx_asin` (`asin`),
    KEY `idx_asin_country` (`asin_country`),
    KEY `idx_operation_tag_id` (`tag_id`),
    KEY `idx_created_at` (`create_time`),
    CONSTRAINT `fk_operation_tag` FOREIGN KEY (`tag_id`) REFERENCES `amz_tag` (`id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='商品操作记录表';

-- ---------------------------------------------------------------------------
-- 7. 登录与权限：用户 / 角色 / 用户角色关联
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `amz_role`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `role_name`   VARCHAR(64)  NOT NULL COMMENT '角色名，如「管理员」「运营」「只读」',
    `sort_no`     INT          NOT NULL DEFAULT 100,
    `status`      TINYINT      NOT NULL DEFAULT 1 COMMENT '1=启用 0=停用（只停用，不删除）',
    `remark`      VARCHAR(255)          DEFAULT NULL,
    `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_role_name` (`role_name`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='角色';

CREATE TABLE IF NOT EXISTS `amz_user`
(
    `id`              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `username`        VARCHAR(64)  NOT NULL COMMENT '登录账号',
    `password`        VARCHAR(128) NOT NULL COMMENT '密码，SHA-256 十六进制字符串',
    `real_name`       VARCHAR(64)           DEFAULT NULL COMMENT '姓名/昵称',
    `status`          TINYINT      NOT NULL DEFAULT 1 COMMENT '1=启用 0=停用（只停用，不删除）',
    `last_login_time` DATETIME              DEFAULT NULL COMMENT '最后登录时间',
    `remark`          VARCHAR(255)          DEFAULT NULL,
    `create_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_username` (`username`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='用户';

CREATE TABLE IF NOT EXISTS `amz_user_role`
(
    `id`         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`    BIGINT UNSIGNED NOT NULL,
    `role_id`    BIGINT UNSIGNED NOT NULL,
    `created_at` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_role` (`user_id`, `role_id`),
    KEY `idx_role` (`role_id`),
    CONSTRAINT `fk_ur_role` FOREIGN KEY (`role_id`) REFERENCES `amz_role` (`id`),
    CONSTRAINT `fk_ur_user` FOREIGN KEY (`user_id`) REFERENCES `amz_user` (`id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='用户角色关联';

-- ---------------------------------------------------------------------------
-- 8. 商品列表模块（脚手架自带，与旧系统无关）
-- ---------------------------------------------------------------------------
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
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='Amazon 商品主数据';

-- ---------------------------------------------------------------------------
-- 种子数据
-- ---------------------------------------------------------------------------
INSERT IGNORE INTO `amz_tag_group` (`group_name`, `sort_no`, `status`, `remark`)
VALUES ('产品状态', 0, 1, NULL),
       ('库存状态', 0, 1, NULL),
       ('广告状态', 0, 1, NULL),
       ('促销状态', 0, 1, NULL),
       ('操作类型', 0, 1, NULL),
       ('商品操作类型', 0, 1, '对商品进行了操作，打上标签，可以在订单列表看后续订单变化');

INSERT IGNORE INTO `amz_tag` (`group_id`, `tag_name`, `color`, `sort_no`, `status`, `remark`)
SELECT g.id, t.tag_name, t.color, 0, 1, NULL
FROM (
         SELECT '产品状态' AS group_name, '热销重点' AS tag_name, 'RGB(235,10,10)' AS color UNION ALL
         SELECT '产品状态', '新品待打造', 'RGB(34,241,19)' UNION ALL
         SELECT '产品状态', '账号冻结', 'RGB(51,42,178)' UNION ALL
         SELECT '产品状态', '冻结转移', 'RGB(38,7,151)' UNION ALL
         SELECT '产品状态', '清仓', 'RGB(114,132,161)' UNION ALL
         SELECT '产品状态', '正常销售', 'RGB(14,190,225)' UNION ALL
         SELECT '产品状态', '新品已打造', 'RGB(237,166,12)' UNION ALL
         SELECT '库存状态', '断货预警', 'RGB(237,7,7)' UNION ALL
         SELECT '库存状态', '冗余预警', 'RGB(134,4,4)' UNION ALL
         SELECT '库存状态', '暂停备货', 'RGB(82,242,13)' UNION ALL
         SELECT '库存状态', '正在断货', 'RGB(222,237,12)' UNION ALL
         SELECT '库存状态', '即将断货', 'RGB(239,189,11)' UNION ALL
         SELECT '库存状态', '正常到货', 'RGB(13,175,46)' UNION ALL
         SELECT '库存状态', '运输中', 'RGB(123,10,138)' UNION ALL
         SELECT '广告状态', '花费过高', 'RGB(231,101,13)' UNION ALL
         SELECT '广告状态', '未打广告', 'RGB(27,12,237)' UNION ALL
         SELECT '广告状态', '健康不调整', 'RGB(15,230,18)' UNION ALL
         SELECT '广告状态', '测试阶段', 'RGB(13,94,155)' UNION ALL
         SELECT '广告状态', '有成熟出单词', 'RGB(229,21,201)' UNION ALL
         SELECT '广告状态', '过季收广告', 'RGB(232,23,145)' UNION ALL
         SELECT '促销状态', '秒杀', 'RGB(245,216,25)' UNION ALL
         SELECT '促销状态', '价格折扣', 'RGB(210,26,234)' UNION ALL
         SELECT '促销状态', '无促销活动', 'RGB(25,225,58)' UNION ALL
         SELECT '促销状态', '大促', 'RGB(18,222,208)' UNION ALL
         SELECT '操作类型', '价格调整', 'RGB(235,37,15)' UNION ALL
         SELECT '操作类型', '标题/五点修改', 'RGB(249,196,6)' UNION ALL
         SELECT '操作类型', '广告调整', 'RGB(230,138,10)' UNION ALL
         SELECT '操作类型', 'A+修改', 'RGB(14,225,50)' UNION ALL
         SELECT '操作类型', 'vine', 'RGB(108,45,225)' UNION ALL
         SELECT '商品操作类型', '修改价格', 'RGB(145,13,33)' UNION ALL
         SELECT '商品操作类型', '修改标题', 'RGB(162,6,105)' UNION ALL
         SELECT '商品操作类型', '修改五点', 'RGB(8,135,160)' UNION ALL
         SELECT '商品操作类型', '修改A+', 'RGB(9,26,154)' UNION ALL
         SELECT '商品操作类型', '修改主图', 'RGB(208,11,90)' UNION ALL
         SELECT '商品操作类型', '调整广告', 'RGB(213,106,7)' UNION ALL
         SELECT '商品操作类型', '提报活动', 'RGB(48,161,8)' UNION ALL
         SELECT '商品操作类型', '其他操作', 'RGB(168,200,9)'
     ) t
         JOIN `amz_tag_group` g ON g.`group_name` = t.group_name;

INSERT IGNORE INTO `amz_product` (`asin`, `title`, `brand`, `category`, `price`, `rating`, `review_count`, `seller`, `bsr`)
VALUES ('B0DEMO0001', 'Wireless Noise Cancelling Earbuds, 40H Playtime, IPX5 Waterproof', 'NovaSound', 'Electronics', 59.99, 4.5, 18234,
        'NovaSound Official', 128),
       ('B0DEMO0002', 'Stainless Steel Insulated Water Bottle 32oz, Leak Proof', 'HydraPeak', 'Home & Kitchen', 24.95, 4.7, 43120,
        'HydraPeak Store', 45),
       ('B0DEMO0003', 'Ergonomic Office Chair with Lumbar Support, Mesh Back', 'SitWell', 'Home & Kitchen', 189.00, 4.3, 5621,
        'SitWell Direct', 892),
       ('B0DEMO0004', 'Portable Charger 20000mAh, 22.5W Fast Charging, Dual Output', 'VoltEdge', 'Electronics', 35.99, 4.4, 21450,
        'VoltEdge Tech', 210),
       ('B0DEMO0005', 'Adjustable Dumbbell Set 5-25 lbs, Quick-Change Weights', 'IronCore', 'Sports & Outdoors', 149.99, 4.6, 3890,
        'IronCore Fitness', 1340),
       ('B0DEMO0006', 'LED Desk Lamp with Wireless Charging, 3 Color Modes', 'Lumio', 'Home & Kitchen', 39.99, 4.2, 9870,
        'Lumio Home', 640),
       ('B0DEMO0007', 'Resistance Bands Set of 5, Non-Slip Handles, Carry Bag', 'FlexFit', 'Sports & Outdoors', 19.99, 4.8, 67210,
        'FlexFit Gear', 38),
       ('B0DEMO0008', 'Bluetooth Mechanical Keyboard 75%, Hot-Swappable, RGB', 'KeyForge', 'Electronics', 89.00, 4.5, 4210,
        'KeyForge Labs', 1520);
-- ---------------------------------------------------------------------------
-- 登录相关种子数据：默认管理员 admin / admin123（首次登录后请立即修改）
-- 重置密码：UPDATE amz_user SET password = SHA2('新密码', 256) WHERE username = 'admin';
-- ---------------------------------------------------------------------------
INSERT IGNORE INTO `amz_role` (`role_name`, `sort_no`, `status`, `remark`)
VALUES ('管理员', 10, 1, '全部权限：业务数据、基础设置、用户管理'),
       ('运营', 20, 1, '业务数据读写，不含基础设置与用户管理'),
       ('只读', 30, 1, '仅可浏览各页面');

INSERT IGNORE INTO `amz_user` (`username`, `password`, `real_name`, `status`, `remark`)
VALUES ('admin', '240be518fabd2724ddb6f04eeb1da5967448d7e831c08c8fa822809f74c720a9', '管理员', 1,
        '初始账号，登录后请修改密码');

INSERT IGNORE INTO `amz_user_role` (`user_id`, `role_id`)
SELECT u.`id`, r.`id`
FROM `amz_user` u
         JOIN `amz_role` r ON r.`role_name` = '管理员'
WHERE u.`username` = 'admin';