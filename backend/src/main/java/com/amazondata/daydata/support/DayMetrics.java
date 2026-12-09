package com.amazondata.daydata.support;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 日数据的指标解析与标签判定。
 *
 * <p>规则沿用旧系统：与「上一条有数据的记录」对比，得出价格变化 / 排名上升 /
 * 星级下降 / 评论下降四类对比标签，再加上购物车无、缺失数据两类状态标签。</p>
 */
public final class DayMetrics {

    private static final Pattern FLOAT_TOKEN = Pattern.compile("-?\\d[\\d,.]*");
    private static final Pattern NON_DIGIT = Pattern.compile("[^\\d]");
    private static final List<String> MISSING_VALUES = List.of("", "无", "none", "null", "n/a", "na");

    /** 标签定义：键 → 展示名 / 颜色 / 分组（risk 优先于 attention）。 */
    public static final Map<String, TagDef> TAGS = new LinkedHashMap<>();

    static {
        TAGS.put("rank_up", new TagDef("排名上升", "blue", "attention"));
        TAGS.put("star_down", new TagDef("星级下降", "yellow", "attention"));
        TAGS.put("reviews_down", new TagDef("评论下降", "green", "attention"));
        TAGS.put("price_changed", new TagDef("价格变化", "red", "risk"));
        TAGS.put("buy_box_missing", new TagDef("购物车无", "purple", "risk"));
        TAGS.put("missing", new TagDef("缺失数据", "gray", "attention"));
    }

    /** 汇总字段顺序与旧系统一致。 */
    public static final List<String> SUMMARY_KEYS = List.of(
            "risk_count", "attention_count", "price_changed", "rank_up",
            "star_down", "reviews_down", "missing", "buy_box_missing", "comparison_available");

    public static final List<String> METRIC_FILTERS = List.of(
            "all", "risk", "attention", "price_changed", "rank_up", "star_down", "reviews_down", "missing");

    public record TagDef(String label, String color, String group) {
    }

    private DayMetrics() {
    }

    /** 只保留数字，与旧系统的 parse_integer_metric 一致。 */
    public static Integer parseIntMetric(Object value) {
        if (value == null) {
            return null;
        }
        String digits = NON_DIGIT.matcher(String.valueOf(value)).replaceAll("");
        return digits.isEmpty() ? null : Integer.valueOf(digits);
    }

    /** 解析价格/星级：兼容 "$20.99"、"1,234.5"、"1.234,5" 等写法。 */
    public static Double parseFloatMetric(Object value) {
        if (value == null) {
            return null;
        }
        Matcher matcher = FLOAT_TOKEN.matcher(String.valueOf(value).trim());
        if (!matcher.find()) {
            return null;
        }
        String token = matcher.group();
        if (token.contains(",") && token.contains(".")) {
            token = token.lastIndexOf(',') > token.lastIndexOf('.')
                    ? token.replace(".", "").replace(',', '.')
                    : token.replace(",", "");
        } else if (token.contains(",")) {
            String[] parts = token.split(",");
            token = parts.length == 2 && parts[1].length() >= 1 && parts[1].length() <= 2
                    ? token.replace(',', '.')
                    : token.replace(",", "");
        } else if (token.chars().filter(ch -> ch == '.').count() > 1) {
            int lastDot = token.lastIndexOf('.');
            token = token.substring(0, lastDot).replace(".", "") + token.substring(lastDot);
        }
        try {
            return Double.valueOf(token);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /** Buy Box、BSR、评论、星级（有购物车时还要价格）任一为空即视为缺失。 */
    public static boolean isMissing(Map<String, Object> record) {
        String buyBox = text(record.get("buy_box"));
        if (!"0".equals(buyBox) && !"1".equals(buyBox)) {
            return true;
        }
        List<String> required = new ArrayList<>(List.of("bsr", "reviews", "star"));
        if ("1".equals(buyBox)) {
            required.add("price");
        }
        for (String field : required) {
            String value = text(record.get(field));
            if (MISSING_VALUES.contains(value.toLowerCase())) {
                return true;
            }
        }
        return false;
    }

    /** 与上一条有数据的记录比较，得到各项标记。previous 为 null 表示无可对比数据。 */
    public static Map<String, Boolean> flags(Map<String, Object> record, Map<String, Object> previous) {
        boolean hasBuyBox = "1".equals(text(record.get("buy_box")));
        boolean previousHasBuyBox = previous != null && "1".equals(text(previous.get("buy_box")));

        Double priceNow = hasBuyBox ? parseFloatMetric(record.get("price")) : null;
        Double priceBefore = previousHasBuyBox ? parseFloatMetric(previous.get("price")) : null;
        Integer bsrNow = parseIntMetric(record.get("bsr"));
        Integer bsrBefore = previous == null ? null : parseIntMetric(previous.get("bsr"));
        Double starNow = parseFloatMetric(record.get("star"));
        Double starBefore = previous == null ? null : parseFloatMetric(previous.get("star"));
        Integer reviewsNow = parseIntMetric(record.get("reviews"));
        Integer reviewsBefore = previous == null ? null : parseIntMetric(previous.get("reviews"));

        Map<String, Boolean> flags = new LinkedHashMap<>();
        flags.put("price_changed", priceNow != null && priceBefore != null && !priceNow.equals(priceBefore));
        flags.put("rank_up", bsrNow != null && bsrBefore != null && bsrNow > bsrBefore);
        flags.put("star_down", starNow != null && starBefore != null && starNow < starBefore);
        flags.put("reviews_down", reviewsNow != null && reviewsBefore != null && reviewsNow < reviewsBefore);
        flags.put("missing", isMissing(record));
        flags.put("buy_box_missing", "0".equals(text(record.get("buy_box"))));
        flags.put("comparison_available", previous != null);
        return flags;
    }

    /** 命中标记的标签列表（按 TAGS 的顺序）。 */
    public static List<Map<String, Object>> tags(Map<String, Boolean> flags) {
        List<Map<String, Object>> tags = new ArrayList<>();
        TAGS.forEach((key, def) -> {
            if (Boolean.TRUE.equals(flags.get(key))) {
                Map<String, Object> tag = new LinkedHashMap<>();
                tag.put("key", key);
                tag.put("label", def.label());
                tag.put("color", def.color());
                tag.put("group", def.group());
                tags.add(tag);
            }
        });
        return tags;
    }

    /** 标签定义（给前端渲染颜色用）。 */
    public static Map<String, Map<String, String>> definitions() {
        Map<String, Map<String, String>> result = new LinkedHashMap<>();
        TAGS.forEach((key, def) -> {
            Map<String, String> value = new LinkedHashMap<>();
            value.put("label", def.label());
            value.put("color", def.color());
            value.put("group", def.group());
            result.put(key, value);
        });
        return result;
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}