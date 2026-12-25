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
