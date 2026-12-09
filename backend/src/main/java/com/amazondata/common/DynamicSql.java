package com.amazondata.common;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 动态列写入辅助：业务表列名来自 information_schema，SQL 片段仅拼接白名单列名，
 * 取值一律走占位符，避免把外部数据拼进 SQL。
 */
public final class DynamicSql {

    private DynamicSql() {
    }

    /** 批量插入，列取所有行的并集，缺列的行按 null 写入。 */
    public static int insertRows(JdbcTemplate jdbc, String table, List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) {
            return 0;
        }
        verifyIdentifier(table);
        Set<String> columns = new TreeSet<>();
        for (Map<String, Object> row : rows) {
            columns.addAll(row.keySet());
        }
        columns.forEach(DynamicSql::verifyIdentifier);
        List<String> ordered = new ArrayList<>(columns);

        String columnSql = String.join(", ", ordered.stream().map(column -> "`" + column + "`").toList());
        String valuesSql = String.join(", ", ordered.stream().map(column -> "?").toList());
        String sql = "INSERT INTO `" + table + "` (" + columnSql + ") VALUES (" + valuesSql + ")";

        jdbc.batchUpdate(sql, rows, Math.min(rows.size(), 500), (statement, row) -> {
            for (int index = 0; index < ordered.size(); index++) {
                statement.setObject(index + 1, row.get(ordered.get(index)));
            }
        });
        return rows.size();
    }

    /** 按主键以外的条件更新，字段名仅允许字母、数字与下划线。 */
    public static int updateById(JdbcTemplate jdbc, String table, String idColumn, Object id,
                                 Map<String, Object> fields) {
        return update(jdbc, table, idColumn + " = ?", List.of(id), fields);
    }

    /** WHERE 片段以占位符书写（例如 "asin = ? AND country = ?"），参数顺序与 whereParams 一致。 */
    public static int update(JdbcTemplate jdbc, String table, String whereClause, List<Object> whereParams,
                             Map<String, Object> fields) {
        if (fields == null || fields.isEmpty()) {
            return 0;
        }
        verifyIdentifier(table);
        Set<String> columns = new LinkedHashSet<>(fields.keySet());
        columns.forEach(DynamicSql::verifyIdentifier);
        String setSql = String.join(", ", columns.stream().map(column -> "`" + column + "` = ?").toList());
        String sql = "UPDATE `" + table + "` SET " + setSql + " WHERE " + whereClause;

        List<Object> params = new ArrayList<>(fields.values());
        params.addAll(whereParams);
        return jdbc.update(sql, params.toArray());
    }

    private static void verifyIdentifier(String identifier) {
        if (identifier == null || !identifier.matches("[A-Za-z0-9_]+")) {
            throw BizException.serverError("非法的数据库标识符：" + identifier);
        }
    }
}