package com.amazondata.basic.support;

import com.amazondata.common.BizException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 基本信息可编辑字段的校验规则，对齐旧系统的字段白名单与长度限制。
 */
public final class EditableFields {

    /** 文本字段 → 最大长度 */
    public static final Map<String, Integer> TEXT_LIMITS = new LinkedHashMap<>();

    /** 状态标签字段 → 所属标签组名称 */
    public static final Map<String, String> TAG_FIELDS = new LinkedHashMap<>();

    public static final Set<String> DATE_FIELDS = Set.of("select_date", "obsolete_date");

    /** 金额字段（DECIMAL(10,2)），可编辑，空值表示清空 */
    public static final Set<String> DECIMAL_FIELDS = Set.of("price");

    private static final BigDecimal MAX_PRICE = new BigDecimal("99999999.99");

    public static final Set<String> EDITABLE_FIELDS = new LinkedHashSet<>();

    static {
        TEXT_LIMITS.put("name", 255);
        TEXT_LIMITS.put("seller_sku", 50);
        TEXT_LIMITS.put("country_name", 50);
        TEXT_LIMITS.put("group", 20);
        TEXT_LIMITS.put("remark", 255);
        TEXT_LIMITS.put("title", 100);
        TEXT_LIMITS.put("point", 100);
        TEXT_LIMITS.put("senior_a", 100);
        TEXT_LIMITS.put("deal", 100);
        TEXT_LIMITS.put("deal_date", 100);
        TEXT_LIMITS.put("deal_end_date", 100);
        TEXT_LIMITS.put("stock_remark", 1000);

        TAG_FIELDS.put("product_status", "产品状态");
        TAG_FIELDS.put("inventory_status", "库存状态");
        TAG_FIELDS.put("ad_status", "广告状态");
        TAG_FIELDS.put("promotion_status", "促销状态");

        EDITABLE_FIELDS.addAll(TEXT_LIMITS.keySet());
        EDITABLE_FIELDS.addAll(DATE_FIELDS);
        EDITABLE_FIELDS.addAll(DECIMAL_FIELDS);
        EDITABLE_FIELDS.add("status");
        EDITABLE_FIELDS.addAll(TAG_FIELDS.keySet());
    }

    private EditableFields() {
    }

    /**
     * 按字段类型归一化提交内容，任何非法输入都会抛 400。
     */
    public static Map<String, Object> normalize(Map<String, Object> payload) {
        if (payload == null || payload.isEmpty()) {
            throw BizException.badRequest("至少需要一个可编辑字段");
        }
        List<String> unknown = payload.keySet().stream()
                .filter(field -> !EDITABLE_FIELDS.contains(field))
                .sorted()
                .toList();
        if (!unknown.isEmpty()) {
            throw BizException.badRequest("不支持的字段：" + String.join(", ", unknown));
        }

        Map<String, Object> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : payload.entrySet()) {
            String field = entry.getKey();
            Object value = entry.getValue();
            if (TEXT_LIMITS.containsKey(field)) {
                normalized.put(field, normalizeText(field, value, TEXT_LIMITS.get(field)));
            } else if (DATE_FIELDS.contains(field)) {
                normalized.put(field, normalizeDate(field, value));
            } else if (DECIMAL_FIELDS.contains(field)) {
                normalized.put(field, normalizeDecimal(field, value));
            } else if ("status".equals(field)) {
                normalized.put(field, normalizeInteger(field, value, Set.of(0, 1)));
            } else if (TAG_FIELDS.containsKey(field)) {
                normalized.put(field, normalizeInteger(field, value, null));
            }
        }
        return normalized;
    }

    private static String normalizeText(String field, Object value, int limit) {
        if (value == null) {
            return null;
        }
        if (!(value instanceof String text)) {
            throw BizException.badRequest(field + " 必须是字符串或空值");
        }
        String trimmed = text.trim();
        if (trimmed.length() > limit) {
            throw BizException.badRequest(field + " 最多 " + limit + " 个字符");
        }
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 金额字段归一化为两位小数的数值；空串 / null 表示清空（入库 NULL）。
     *
     * <p>兼容前端数字或字符串提交，允许带 ¥ / ￥ / $ / 千分位 / 「元」的文本。</p>
     */
    private static BigDecimal normalizeDecimal(String field, Object value) {
        if (value == null) {
            return null;
        }
        BigDecimal parsed;
        if (value instanceof BigDecimal decimal) {
            parsed = decimal;
        } else if (value instanceof Number number) {
            parsed = new BigDecimal(number.toString());
        } else if (value instanceof String text) {
            String cleaned = text.trim().replaceAll("[¥￥$,\\s元]", "");
            if (cleaned.isEmpty()) {
                return null;
            }
            try {
                parsed = new BigDecimal(cleaned);
            } catch (NumberFormatException ex) {
                throw BizException.badRequest(field + " 必须是数字或空值");
            }
        } else {
            throw BizException.badRequest(field + " 必须是数字或空值");
        }
        if (parsed.signum() < 0) {
            throw BizException.badRequest(field + " 不能为负数");
        }
        if (parsed.compareTo(MAX_PRICE) > 0) {
            throw BizException.badRequest(field + " 超出允许范围（最大 " + MAX_PRICE + "）");
        }
        return parsed.setScale(2, RoundingMode.HALF_UP);
    }

    private static String normalizeDate(String field, Object value) {
        if (value == null || "".equals(value)) {
            return null;
        }
        if (!(value instanceof String text)) {
            throw BizException.badRequest(field + " 必须是 ISO 日期（YYYY-MM-DD）或空值");
        }
        try {
            return LocalDate.parse(text.trim()).toString();
        } catch (DateTimeParseException ex) {
            throw BizException.badRequest(field + " 必须是 ISO 日期（YYYY-MM-DD）");
        }
    }

    private static Integer normalizeInteger(String field, Object value, Set<Integer> allowed) {
        if (value == null || "".equals(value)) {
            return null;
        }
        int parsed;
        if (value instanceof Integer number) {
            parsed = number;
        } else if (value instanceof Number number) {
            double raw = number.doubleValue();
            if (raw != Math.floor(raw)) {
                throw BizException.badRequest(field + " 必须是整数或空值");
            }
            parsed = (int) raw;
        } else if (value instanceof String text) {
            try {
                parsed = Integer.parseInt(text.trim());
            } catch (NumberFormatException ex) {
                throw BizException.badRequest(field + " 必须是整数或空值");
            }
        } else {
            throw BizException.badRequest(field + " 必须是整数或空值");
        }
        if (allowed != null && !allowed.contains(parsed)) {
            throw BizException.badRequest(field + " 只能取：" + allowed.stream().sorted().toList());
        }
        return parsed;
    }
}