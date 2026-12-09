package com.amazondata.common;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 行数据序列化工具：把 JDBC 返回的行统一成前端可直接渲染的结构。
 *
 * <p>沿用 Flask 端的行为：NULL 输出空串、日期输出 ISO 文本、BLOB 输出 UTF-8 文本，
 * 其余类型原样返回。</p>
 */
public final class RowValues {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private RowValues() {
    }

    /** 逐列序列化一行，null 值转为空串。 */
    public static Map<String, Object> serializeRow(Map<String, Object> row) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (row == null) {
            return result;
        }
        row.forEach((key, value) -> result.put(key, serialize(value)));
        return result;
    }

    /** 单个值序列化；null 转为空串，与原系统的展示约定一致。 */
    public static Object serialize(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof byte[] bytes) {
            return new String(bytes, StandardCharsets.UTF_8);
        }
        if (value instanceof java.sql.Date date) {
            return date.toLocalDate().format(DATE);
        }
        if (value instanceof Timestamp timestamp) {
            return timestamp.toLocalDateTime().format(DATE_TIME);
        }
        if (value instanceof LocalDate date) {
            return date.format(DATE);
        }
        if (value instanceof LocalDateTime dateTime) {
            return dateTime.format(DATE_TIME);
        }
        return value;
    }

    /** 取字符串形式的值，null → 空串。 */
    public static String text(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof byte[] bytes) {
            return new String(bytes, StandardCharsets.UTF_8);
        }
        return String.valueOf(value).trim();
    }

    /** 是否为空白串（null、空串、纯空格）。 */
    public static boolean blank(Object value) {
        return text(value).isEmpty();
    }

    /** 字符串转 BigDecimal，失败返回 null。 */
    public static BigDecimal decimal(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /** 从 Map 中取一个 int 值，缺省用 defaultValue。 */
    public static int intValue(Object value, int defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            return defaultValue;
        }
    }
}