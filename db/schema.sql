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
    `seller_sku_site`  VARCHAR(200)          DEFAULT NULL COMMENT 'seller_sku + site（账号简称），用于区分同一 SKU 的多账号记录',
    `asin_site`        VARCHAR(100)          DEFAULT NULL COMMENT 'asin + site（账号简称），用于区分同一 ASIN 的多账号记录',
    `site`             VARCHAR(10)           DEFAULT NULL COMMENT '账号简称，取导入模板「简称」列，如 UQM/LCU',
    `price`            DECIMAL(10, 2)        DEFAULT NULL COMMENT '价格，取导入模板「价格」列',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_asin_sku_site` (`asin`, `seller_sku_site`),
    KEY `idx_status` (`status`),
    KEY `idx_asin_country` (`asin_country`),
    KEY `idx_seller_sku_site` (`seller_sku_site`),
    KEY `idx_asin_site` (`asin_site`)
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
    `id`                    BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键id',
    `data_id`               VARCHAR(100)      DEFAULT NULL COMMENT '关联 amazon_data.id',
    `product_name`          VARCHAR(255)      DEFAULT NULL COMMENT '产品名',
    `stock_date`            DATE              DEFAULT NULL COMMENT '备货日期',
    `available_inventory`   INT               DEFAULT NULL COMMENT '可用库存',
    `in_transit`            INT               DEFAULT NULL COMMENT '在途数量',
    `pending_order`         INT               DEFAULT NULL COMMENT '待建单数量',
    `adjustment_amount`     INT               DEFAULT NULL COMMENT '调整量',
    `overdue_reassignment`  INT               DEFAULT NULL COMMENT '超期改派',
    `stocking_method`       VARCHAR(10)       DEFAULT NULL COMMENT '本次备货方式',
    `sea_quantity`          INT               DEFAULT NULL COMMENT '海运数量',
    `air_quantity`          INT               DEFAULT NULL COMMENT '空运数量',
    `asin`                  VARCHAR(20)       DEFAULT NULL COMMENT 'asin',
    `seller_sku`            VARCHAR(500)      DEFAULT NULL,
    `asin_country`          VARCHAR(50)       DEFAULT NULL COMMENT '辅助列',
    `stock_year`            SMALLINT          DEFAULT NULL COMMENT '备货年份',
    `stock_week`            TINYINT UNSIGNED  DEFAULT NULL COMMENT 'ISO 周次 1-53',
    `week_label`            VARCHAR(10)       DEFAULT NULL COMMENT '周次标签，如 2026W51',
    `source_file`           VARCHAR(255)      DEFAULT NULL COMMENT '来源文件名',
    `site`                  VARCHAR(10)       DEFAULT NULL COMMENT '站点代码 us/ca/eu...',
    `group_name`            VARCHAR(50)       DEFAULT NULL COMMENT '小组',
    `account_name`          VARCHAR(100)      DEFAULT NULL COMMENT '账号全称',
    `account`               VARCHAR(32)       DEFAULT NULL COMMENT '账号',
    `account_id`            VARCHAR(50)       DEFAULT NULL COMMENT '账号ID',
    `salesperson`           VARCHAR(50)       DEFAULT NULL COMMENT '销售',
    `fnsku`                 VARCHAR(50)       DEFAULT NULL COMMENT 'FNSKU',
    `erp_sku`               VARCHAR(100)      DEFAULT NULL COMMENT 'ERP SKU',
    `product_type`          VARCHAR(20)       DEFAULT NULL COMMENT '新品/老品',
    `site_category`         VARCHAR(50)       DEFAULT NULL COMMENT '站点分类 北美/欧洲',
    `mark`                  VARCHAR(500)      DEFAULT NULL COMMENT '标识',
    `product_attr`          VARCHAR(50)       DEFAULT NULL COMMENT '产品属性 敏感/普货',
    `fba_size_catalog`      VARCHAR(50)       DEFAULT NULL COMMENT '尺寸分段 标准/大件',
    `capacity_level`        VARCHAR(10)       DEFAULT NULL COMMENT '库容等级',
    `weighted_sales`        DECIMAL(16, 6)    DEFAULT NULL COMMENT '加权销量',
    `support_days`          DECIMAL(16, 6)    DEFAULT NULL COMMENT '可支撑天数',
    `sellable_days`         DECIMAL(16, 6)    DEFAULT NULL COMMENT '可售卖天数',
    `predicted_daily_sales` DECIMAL(16, 6)    DEFAULT NULL COMMENT '销售预判加权日均销量',
    `predicted_support_days` DECIMAL(16, 6)   DEFAULT NULL COMMENT '销售预判可支撑天数',
    `avg_lead_time`         DECIMAL(10, 2)    DEFAULT NULL COMMENT '交期均值',
    `first_leg_method`      VARCHAR(30)       DEFAULT NULL COMMENT '头程配送方式',
    `air_arrival_days`      DECIMAL(10, 2)    DEFAULT NULL COMMENT '空运到货天数',
    `fast_sea_arrival_days` DECIMAL(10, 2)    DEFAULT NULL COMMENT '快海到货天数',
    `express_arrival_days`  DECIMAL(10, 2)    DEFAULT NULL COMMENT '快递到货天数',
    `stock_quantity`        INT               DEFAULT NULL COMMENT '销售建议备货数量',
    `other_quantity`        INT               DEFAULT NULL COMMENT '销售建议其他运输方式数量',
    `sales_judge_operation` VARCHAR(10)       DEFAULT NULL COMMENT '销售判断是否运营',
    `adjusted_support_days` DECIMAL(16, 6)    DEFAULT NULL COMMENT '调整后备货预计可支撑天数',
    `gross_weight`          DECIMAL(10, 3)    DEFAULT NULL COMMENT '毛重 kg',
    `dimensions`            VARCHAR(100)      DEFAULT NULL COMMENT '单品尺寸',
    `box_quantity`          INT               DEFAULT NULL COMMENT '装箱数量',
    `box_dimensions`        VARCHAR(100)      DEFAULT NULL COMMENT '装箱尺寸',
    `box_weight`            DECIMAL(10, 3)    DEFAULT NULL COMMENT '整箱重量',
    `min_order_quantity`    INT               DEFAULT NULL COMMENT '最小起订量',
    `supply_status`         VARCHAR(20)       DEFAULT NULL COMMENT '货源状态',
    `is_operation`          VARCHAR(10)       DEFAULT NULL COMMENT '是否运营',
    `peak_months`           VARCHAR(50)       DEFAULT NULL COMMENT '旺季月份',
    `stock_status`          VARCHAR(20)       DEFAULT NULL COMMENT '当前状态 调查中/待建单/已送达/已到货',
    `status_days`           INT               DEFAULT NULL COMMENT '状态停留天数',
    PRIMARY KEY (`id`),
    KEY `idx_stock_date` (`stock_date`),
    KEY `idx_data_id` (`data_id`),
    KEY `idx_week_label` (`week_label`)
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
-- 8. 发运单信息（amz_shipment_order）
--    数据来自「sku 维度」导出文件，按 seller_sku + 账号简称 匹配
--    amazon_data.seller_sku_site 后过滤入库；产品名称不落库，列表关联 amazon_data.name
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `amz_shipment_order`
(
    `id`                     BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键id',
    `site`                   VARCHAR(20)   DEFAULT NULL COMMENT '账号简称（sku维度-账号简称）',
    `account_id`             VARCHAR(40)   DEFAULT NULL COMMENT '账号ID（sku维度-account_id）',
    `shipment_batch_no`      VARCHAR(64)   DEFAULT NULL COMMENT '发运批号（sku维度-发运批号）',
    `platform_order_no`      VARCHAR(64)   DEFAULT NULL COMMENT '平台订单号，即 FBA 货件号（sku维度-平台订单号）',
    `platform_order_status`  VARCHAR(32)   DEFAULT NULL COMMENT '平台订单号状态，如 WORKING/SHIPPED/CLOSED（sku维度-平台订单号状态）',
    `logistics_type`         VARCHAR(32)   DEFAULT NULL COMMENT '物流类型，如 海运散货/空运/陆运/WCPS（sku维度-物流类型）',
    `shipment_no`            VARCHAR(64)   DEFAULT NULL COMMENT '发运单号（sku维度-发运单号）',
    `logistics_method`       VARCHAR(255)  DEFAULT NULL COMMENT '物流方式，如 YM186-UPS_GROUND_美东UPS（sku维度-物流方式）',
    `shipping_warehouse`     VARCHAR(128)  DEFAULT NULL COMMENT '发货仓库（sku维度-发货仓库）',
    `arrival_warehouse`      VARCHAR(64)   DEFAULT NULL COMMENT '到货仓库，即 FBA 仓库代码，如 LGB8（sku维度-到货仓库）',
    `arrival_warehouse_name` VARCHAR(128)  DEFAULT NULL COMMENT '到货仓库名称（sku维度-到货仓库名称）',
    `tracking_no`            VARCHAR(1000) DEFAULT NULL COMMENT '物流单号，多个以逗号分隔（sku维度-物流单号）',
    `seller_sku`             VARCHAR(100)  DEFAULT NULL COMMENT 'SellerSKU，入库时与 site 拼接匹配基本信息表 seller_sku_site（sku维度-seller_sku）',
    `quantity`               INT           DEFAULT NULL COMMENT '数量，取「实际发运数量」（sku维度-实际发运数量）',
    `shipment_status`        VARCHAR(64)   DEFAULT NULL COMMENT '状态，取「发运单状态」，如 平台仓全部上架/已作废（sku维度-发运单状态）',
    `shipment_date`          DATE          DEFAULT NULL COMMENT '发运日，取「发运单号生成时间」的日期部分（sku维度-发运单号生成时间）',
    `arrival_date`           DATE          DEFAULT NULL COMMENT '到货日（导入时取「初始配送时段」开始日期，备货表导入后按交期均值+到货天数重算；CLOSED 取上架完成时间）',
    `in_transit_days`        INT           DEFAULT NULL COMMENT '在途天数（交期均值+海运/空运到货天数+快递到货天数；CLOSED 为 上架完成时间-发运日）',
    `listing_time`           DATETIME      DEFAULT NULL COMMENT '上架完成时间（sku维度-上架完成时间）',
    `source_create_time`     DATETIME      DEFAULT NULL COMMENT '源数据创建时间（sku维度-创建时间）',
    `source_update_time`     DATETIME      DEFAULT NULL COMMENT '源数据更新时间（sku维度-更新时间）',
    `created_at`             DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间',
    `updated_at`             DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_shipment_no` (`shipment_no`),
    KEY `idx_seller_sku` (`seller_sku`),
    KEY `idx_shipment_status` (`shipment_status`),
    KEY `idx_shipment_date` (`shipment_date`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT = '发运单信息表（sku维度过滤入库）';

-- ---------------------------------------------------------------------------
-- 9. 商品列表模块（脚手架自带，与旧系统无关）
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
-- ---------------------------------------------------------------------------
-- 10. 广告推广数据（amz_ad_product_push）
--     数据来自每周「商品推广表」文件夹（如 0BC-20261027.xlsx），按
--     「文件名日期 + 账号简称 + 广告组名称」分组聚合后入库，每个分组一条数据
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `amz_ad_product_push`
(
    `id`            BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键id',
    `stat_date`     DATE          NOT NULL COMMENT '数据日期，取导入文件名中的日期（0BC-20261027.xlsx → 2026-10-27）',
    `account_short` VARCHAR(32)   NOT NULL DEFAULT '' COMMENT '账号简称，取导入文件名前缀（0BC-20261027.xlsx → 0BC）',
    `portfolio_name` VARCHAR(255) DEFAULT NULL COMMENT '广告组合名称（商品推广表-广告组合名称，组内取众数）',
    `currency`      VARCHAR(16)   DEFAULT NULL COMMENT '货币（商品推广表-货币）',
    `campaign_name` VARCHAR(255)  DEFAULT NULL COMMENT '广告活动名称（商品推广表-广告活动名称，组内取众数）',
    `ad_group_name` VARCHAR(255)  NOT NULL COMMENT '广告组名称（商品推广表-广告组名称，导入分组键）',
    `country`       VARCHAR(64)   DEFAULT NULL COMMENT '国家/地区（商品推广表-国家/地区，组内取众数）',
    `ad_sku`        VARCHAR(500)  DEFAULT NULL COMMENT '广告SKU（商品推广表-广告SKU，组内取众数）',
    `ad_asin`       VARCHAR(32)   DEFAULT NULL COMMENT '广告ASIN（商品推广表-广告ASIN，组内取众数）',
    `impressions`   BIGINT        NOT NULL DEFAULT 0 COMMENT '展示量（组内求和）',
    `clicks`        BIGINT        NOT NULL DEFAULT 0 COMMENT '点击量（组内求和）',
    `cpc`           DECIMAL(12,4) DEFAULT NULL COMMENT '单次点击成本 (CPC)，组内有点击记录的平均值',
    `spend`         DECIMAL(14,4) NOT NULL DEFAULT 0 COMMENT '花费（组内求和）',
    `sales_7d`      DECIMAL(14,4) NOT NULL DEFAULT 0 COMMENT '7天总销售额（组内求和）',
    `units_7d`      INT           NOT NULL DEFAULT 0 COMMENT '7天总销售量(#)（组内求和）',
    `acos`          DECIMAL(14,6) DEFAULT NULL COMMENT 'ACOS = 花费 / 7天总销售额（分组求和后计算，小数形式）',
    `cvr`           DECIMAL(12,6) DEFAULT NULL COMMENT 'CVR = 7天总销售量 / 点击量（分组求和后计算，小数形式）',
    `ctr`           DECIMAL(12,6) DEFAULT NULL COMMENT 'CTR = 点击量 / 展示量（分组求和后计算，小数形式）',
    `tacos`         DECIMAL(14,6) DEFAULT NULL COMMENT 'TACOS，总广告投入产出比，导入时先留空，后续业务写入',
    `source_file`   VARCHAR(255)  DEFAULT NULL COMMENT '来源文件名（如 0BC-20261027.xlsx）',
    `created_at`    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间',
    `updated_at`    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_ad_push_date_account_group` (`stat_date`, `account_short`, `ad_group_name`),
    KEY `idx_ad_push_campaign` (`campaign_name`),
    KEY `idx_ad_push_portfolio` (`portfolio_name`),
    KEY `idx_ad_push_sku` (`ad_sku`),
    KEY `idx_ad_push_country` (`country`),
    KEY `idx_ad_push_date` (`stat_date`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT = '广告推广数据表（商品推广表按日期+账号+广告组聚合）';

CREATE TABLE IF NOT EXISTS `amz_inventory_data` (
    `id`               BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键id',
    `import_date`      DATE          NOT NULL COMMENT '导入日期（导入当天日期）',
    `seller_sku_site`  VARCHAR(200)  DEFAULT NULL COMMENT '辅助列：Seller SKU + 站点简称，对应基本信息表 amazon_data.seller_sku_site',
    `site_code`        VARCHAR(32)   DEFAULT NULL COMMENT '站点简称（如 LMU/LMI/LME）',
    `site`             VARCHAR(32)   DEFAULT NULL COMMENT '站点（如 us/uk/de）',
    `group_name`       VARCHAR(64)   DEFAULT NULL COMMENT '小组（如 成都4组）',
    `seller_sku`       VARCHAR(150)  DEFAULT NULL COMMENT 'Seller SKU',
    `sku`              VARCHAR(150)  DEFAULT NULL COMMENT 'SKU',
    `asin`             VARCHAR(32)   DEFAULT NULL COMMENT 'ASIN',
    `channel`          VARCHAR(32)   DEFAULT NULL COMMENT '渠道（FBA/FBM 等）',
    `listing_status`   VARCHAR(64)   DEFAULT NULL COMMENT 'Listing状态（Active/Inactive 等）',
    `sales_3d`         INT           DEFAULT NULL COMMENT '近3天销量',
    `sales_7d`         INT           DEFAULT NULL COMMENT '近7天销量',
    `sales_15d`        INT           DEFAULT NULL COMMENT '近15天销量',
    `sales_30d`        INT           DEFAULT NULL COMMENT '近30天销量',
    `sales_60d`        INT           DEFAULT NULL COMMENT '近60天销量',
    `sales_90d`        INT           DEFAULT NULL COMMENT '近90天销量',
    `sales_amount_3d`  DECIMAL(14,2) DEFAULT NULL COMMENT '近3天销售额',
    `sales_amount_7d`  DECIMAL(14,2) DEFAULT NULL COMMENT '近7天销售额',
    `sales_amount_15d` DECIMAL(14,2) DEFAULT NULL COMMENT '近15天销售额',
    `sales_amount_30d` DECIMAL(14,2) DEFAULT NULL COMMENT '近30天销售额',
    `sales_amount_60d` DECIMAL(14,2) DEFAULT NULL COMMENT '近60天销售额',
    `sales_amount_90d` DECIMAL(14,2) DEFAULT NULL COMMENT '近90天销售额',
    `buyer_visits`     INT           DEFAULT NULL COMMENT '买家访问次数',
    `sales_status`     VARCHAR(64)   DEFAULT NULL COMMENT '销售状态（如 负利润加快动销）',
    `age_0_90`         INT           DEFAULT NULL COMMENT '库龄在90天内',
    `age_91_180`       INT           DEFAULT NULL COMMENT '库龄在91到180天之间',
    `age_181_270`      INT           DEFAULT NULL COMMENT '库龄在181到270天之间',
    `age_271_365`      INT           DEFAULT NULL COMMENT '库龄在271到365天之间',
    `age_365_plus_non_us_eu` INT     DEFAULT NULL COMMENT '库龄在365天以上（非美英欧使用）',
    `age_366_455_us_eu` INT          DEFAULT NULL COMMENT '库龄在366到455天之间（美英欧使用）',
    `age_456_plus_us_eu` INT         DEFAULT NULL COMMENT '库龄在456天以上（美英欧使用）',
    `total_inventory`  INT           DEFAULT NULL COMMENT '总库存',
    `in_stock`         INT           DEFAULT NULL COMMENT '在库',
    `available`        INT           DEFAULT NULL COMMENT '可配送',
    `unsellable`       INT           DEFAULT NULL COMMENT '不可售',
    `reserved`         INT           DEFAULT NULL COMMENT '预留',
    `in_transit`       INT           DEFAULT NULL COMMENT '在途',
    `pending_order`    INT           DEFAULT NULL COMMENT '建单库存',
    `purchase_cost`    DECIMAL(12,2) DEFAULT NULL COMMENT '采购成本',
    `created_at`       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_inventory_date_sku_site` (`import_date`, `seller_sku_site`),
    KEY `idx_inventory_sku` (`seller_sku`),
    KEY `idx_inventory_asin` (`asin`),
    KEY `idx_inventory_site_code` (`site_code`),
    KEY `idx_inventory_import_date` (`import_date`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT = '库存列表数据表（重点listing报告-导出销售作业Listing列表，按 seller_sku+站点简称 匹配基本信息表过滤）';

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

-- ---------------------------------------------------------------------------
-- 产品订单数周环比 · 定时任务结果表（增长前十 / 下降前十）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `amz_task_week_growth` (
    `id`                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键id',
    `week_label`        VARCHAR(16)  NOT NULL COMMENT '统计周（ISO 周，如 2026W52）',
    `prev_week_label`   VARCHAR(16)  NOT NULL COMMENT '对比周（上一周）',
    `prev2_week_label`  VARCHAR(16)  NOT NULL COMMENT '上上周',
    `prev3_week_label`  VARCHAR(16)  NOT NULL COMMENT '上上上周',
    `rank_no`           INT          NOT NULL COMMENT '周环比增长排名（1-10）',
    `product_name`      VARCHAR(255) NOT NULL COMMENT '产品名（基本信息表 name）',
    `link`              VARCHAR(1000)         DEFAULT NULL COMMENT '产品链接（基本信息表 link）',
    `operation`         VARCHAR(64)           DEFAULT NULL COMMENT '运营（基本信息表 operation）',
    `cur_qty`           INT          NOT NULL DEFAULT 0 COMMENT '统计周销量',
    `prev_qty`          INT          NOT NULL DEFAULT 0 COMMENT '上一周销量',
    `prev2_qty`         INT          NOT NULL DEFAULT 0 COMMENT '上上周销量',
    `prev3_qty`         INT          NOT NULL DEFAULT 0 COMMENT '上上上周销量',
    `diff_qty`          INT          NOT NULL DEFAULT 0 COMMENT '周环比 = 统计周销量 - 上一周销量',
    `stat_date`         DATE         NOT NULL COMMENT '计算日期',
    `created_at`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '写入时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_week_growth_rank` (`week_label`, `prev_week_label`, `rank_no`),
    KEY `idx_week_growth_week` (`week_label`, `prev_week_label`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT = '产品订单数周环比·增长前十（定时任务写入，数据概览查询）';

CREATE TABLE IF NOT EXISTS `amz_task_week_decline` (
    `id`                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键id',
    `week_label`        VARCHAR(16)  NOT NULL COMMENT '统计周（ISO 周，如 2026W52）',
    `prev_week_label`   VARCHAR(16)  NOT NULL COMMENT '对比周（上一周）',
    `prev2_week_label`  VARCHAR(16)  NOT NULL COMMENT '上上周',
    `prev3_week_label`  VARCHAR(16)  NOT NULL COMMENT '上上上周',
    `rank_no`           INT          NOT NULL COMMENT '周环比下降排名（1-10）',
    `product_name`      VARCHAR(255) NOT NULL COMMENT '产品名（基本信息表 name）',
    `link`              VARCHAR(1000)         DEFAULT NULL COMMENT '产品链接（基本信息表 link）',
    `operation`         VARCHAR(64)           DEFAULT NULL COMMENT '运营（基本信息表 operation）',
    `cur_qty`           INT          NOT NULL DEFAULT 0 COMMENT '统计周销量',
    `prev_qty`          INT          NOT NULL DEFAULT 0 COMMENT '上一周销量',
    `prev2_qty`         INT          NOT NULL DEFAULT 0 COMMENT '上上周销量',
    `prev3_qty`         INT          NOT NULL DEFAULT 0 COMMENT '上上上周销量',
    `diff_qty`          INT          NOT NULL DEFAULT 0 COMMENT '周环比 = 统计周销量 - 上一周销量',
    `stat_date`         DATE         NOT NULL COMMENT '计算日期',
    `created_at`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '写入时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_week_decline_rank` (`week_label`, `prev_week_label`, `rank_no`),
    KEY `idx_week_decline_week` (`week_label`, `prev_week_label`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT = '产品订单数周环比·下降前十（定时任务写入，数据概览查询）';
-- ---------------------------------------------------------------------------
-- 系统菜单表（sys_menu）+ 人员-菜单关联表（sys_user_menu）
-- 约定：系统相关表统一使用 sys_ 前缀；所有菜单统一维护在 sys_menu，
-- 前端左侧菜单按登录用户权限读取 sys_user_menu 中分配的菜单（管理员默认全部）。
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_menu`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '菜单ID',
    `parent_id`   BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '父菜单ID，0=顶级',
    `menu_name`   VARCHAR(64)     NOT NULL COMMENT '菜单名称',
    `route_path`  VARCHAR(160)    NOT NULL DEFAULT '' COMMENT '前端路由路径（目录为空）',
    `icon`        VARCHAR(32)     NOT NULL DEFAULT '' COMMENT '菜单图标',
    `permission`  VARCHAR(64)     NOT NULL DEFAULT '' COMMENT '所需权限点（可选）',
    `menu_type`   TINYINT         NOT NULL DEFAULT 2 COMMENT '1=目录 2=页面菜单',
    `sort_no`     INT             NOT NULL DEFAULT 100 COMMENT '排序（越小越靠前）',
    `status`      TINYINT         NOT NULL DEFAULT 1 COMMENT '1=启用 0=停用',
    `remark`      VARCHAR(255)             DEFAULT NULL,
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_menu_parent` (`parent_id`),
    KEY `idx_menu_path` (`route_path`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='系统菜单';

CREATE TABLE IF NOT EXISTS `sys_user_menu`
(
    `id`         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`    BIGINT UNSIGNED NOT NULL COMMENT '用户ID（amz_user.id）',
    `menu_id`    BIGINT UNSIGNED NOT NULL COMMENT '菜单ID（sys_menu.id）',
    `created_at` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_menu` (`user_id`, `menu_id`),
    KEY `idx_um_menu` (`menu_id`),
    CONSTRAINT `fk_sum_user` FOREIGN KEY (`user_id`) REFERENCES `amz_user` (`id`),
    CONSTRAINT `fk_sum_menu` FOREIGN KEY (`menu_id`) REFERENCES `sys_menu` (`id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='人员-菜单关联';

-- 初始化现有菜单（与前端路由一一对应）
INSERT IGNORE INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `route_path`, `icon`, `permission`, `menu_type`, `sort_no`)
VALUES (1, 0, '数据概览', '/overview', '▦', '', 2, 10),
       (2, 0, '基本信息', '/basic-info', 'B', '', 2, 20),
       (3, 0, '待办事项', '/todo-list', '✓', '', 2, 30),
       (4, 0, '订单列表', '/order-data', 'O', '', 2, 40),
       (10, 0, '日跟进', '', 'D', '', 1, 50),
       (11, 10, '日数据跟进', '/day-data', '', '', 2, 10),
       (12, 10, '商品操作日志', '/product-operation-logs', '', '', 2, 20),
       (20, 0, '备货发运', '', '▩', '', 1, 60),
       (21, 20, '备货看板', '/stock-board', '', '', 2, 10),
       (22, 20, '发运单信息', '/shipment-orders', '', '', 2, 20),
       (30, 0, '库存管理', '', 'I', '', 1, 70),
       (31, 30, '库存列表', '/inventory-list', '', '', 2, 10),
       (32, 30, '库存分析', '/inventory-analysis', '', '', 2, 20),
       (40, 0, '广告活动', '', 'A', '', 1, 80),
       (41, 40, '广告监控', '/ad-monitor', '', '', 2, 10),
       (42, 40, '广告提醒', '/ad-alerts', '', '', 2, 20),
       (50, 0, '基础设置', '', '⚙', '', 1, 90),
       (51, 50, '标签组', '/settings/tag-groups', '', 'settings:write', 2, 10),
       (52, 50, '标签', '/settings/tags', '', 'tag:write', 2, 20),
       (53, 50, '用户管理', '/users', '', 'user:manage', 2, 30),
       (54, 50, '操作日志', '/operation-logs', '', '', 2, 40);

-- 存量用户默认分配全部菜单，保持升级前后可见范围一致（新用户由「用户管理」勾选菜单）
INSERT IGNORE INTO `sys_user_menu` (`user_id`, `menu_id`)
SELECT u.`id`, m.`id`
FROM `amz_user` u
         CROSS JOIN `sys_menu` m;
