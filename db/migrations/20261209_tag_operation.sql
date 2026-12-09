-- 2026-12-09：amz_tag 增加所属运营字段（可重复执行）
-- 用法：mysql -u root -p amazon < db/migrations/20261209_tag_operation.sql
--
-- 规则：新增标签时运营账号写入本人 username，管理员/只读账号写空；
--       空值代表全局标签，所有账号可见；运营只能编辑/停用自己创建的标签。

SET @column_exists = (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'amz_tag'
      AND COLUMN_NAME = 'operation'
);

SET @ddl = IF(
    @column_exists = 0,
    'ALTER TABLE `amz_tag` ADD COLUMN `operation` VARCHAR(64) NULL COMMENT ''所属运营（登录用户名），空=全局标签'' AFTER `status`',
    'SELECT ''amz_tag.operation 已存在，跳过'' AS info'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @index_exists = (
    SELECT COUNT(*)
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'amz_tag'
      AND INDEX_NAME = 'idx_tag_operation'
);

SET @ddl = IF(
    @index_exists = 0,
    'ALTER TABLE `amz_tag` ADD INDEX `idx_tag_operation` (`operation`)',
    'SELECT ''idx_tag_operation 已存在，跳过'' AS info'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
