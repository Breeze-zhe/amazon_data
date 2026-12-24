package com.amazondata.common;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 国家名称归一化：订单 Excel 的「国家」列是英文全称（United States），
 * 而 amazon_data.country_name 存中文（美国），订单的 asin_country 又必须与之拼法一致。
 *
 * <p>统一转成中文短名，保证订单表与产品表能按 asin_country 关联上。</p>
 */
public final class CountryNames {

    /** 英文全称 / 常见别名 / 两位代码 → 中文名（与 amazon_data.country_name 取值保持一致） */
    private static final Map<String, String> TO_CHINESE = new LinkedHashMap<>();

    static {
        register("美国", "United States", "United States of America", "USA", "US", "America");
        register("加拿大", "Canada", "CA");
        register("墨西哥", "Mexico", "MX");
        register("英国", "United Kingdom", "UK", "Great Britain", "GB", "England");
        register("德国", "Germany", "DE", "Deutschland");
        register("法国", "France", "FR");
        register("意大利", "Italy", "IT", "Italia");
        register("西班牙", "Spain", "ES", "España");
        register("比利时", "Belgium", "BE", "België");
        register("荷兰", "Netherlands", "NL", "Holland");
        register("瑞典", "Sweden", "SE");
        register("波兰", "Poland", "PL");
        register("澳大利亚", "Australia", "AU");
        register("日本", "Japan", "JP");
        register("新加坡", "Singapore", "SG");
        register("印度", "India", "IN");
        register("阿联酋", "United Arab Emirates", "UAE", "AE");
        register("沙特阿拉伯", "Saudi Arabia", "SA");
        register("巴西", "Brazil", "BR", "Brasil");
        register("土耳其", "Turkey", "TR", "Türkiye");
        register("爱尔兰", "Ireland", "IE");
        register("奥地利", "Austria", "AT");
        register("瑞士", "Switzerland", "CH");
        register("葡萄牙", "Portugal", "PT");
    }

    private CountryNames() {
    }

    private static void register(String chinese, String... aliases) {
        TO_CHINESE.put(normalize(chinese), chinese);
        for (String alias : aliases) {
            TO_CHINESE.putIfAbsent(normalize(alias), chinese);
        }
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase().replaceAll("[\\s._-]+", "");
    }

    /**
     * 归一化为中文国家名。
     *
     * <p>支持三种写法：中文原名、英文全称/别名、两位代码；无法识别时返回原值（去空格），
     * 以便人工核对而不是静默丢弃。</p>
     */
    public static String toChinese(String value) {
        String text = value == null ? "" : value.trim();
        if (text.isEmpty()) {
            return "";
        }
        String mapped = TO_CHINESE.get(normalize(text));
        if (mapped != null) {
            return mapped;
        }
        // 形如「US 美国(US)」的简写列：优先取括号外的中文名
        String fromShort = extractChinese(text);
        if (!fromShort.isEmpty()) {
            return fromShort;
        }
        return text;
    }

    /** 从「US 美国(US)」这类混合写法中提取中文国家名。 */
    private static String extractChinese(String text) {
        String matched = text.replaceAll(".*?([\\u4e00-\\u9fa5]{2,8}).*", "$1");
        if (matched.isEmpty() || matched.equals(text)) {
            return "";
        }
        String chinese = TO_CHINESE.get(normalize(matched));
        return chinese == null ? "" : chinese;
    }

    /** 是否已是受支持的中文国家名。 */
    public static boolean isKnownChinese(String value) {
        return TO_CHINESE.containsKey(normalize(value));
    }
}
