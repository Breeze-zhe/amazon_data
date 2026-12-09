package com.amazondata.basic.support;

import java.util.Map;

/**
 * 按国家简称拼接 Amazon 商品链接，域名映射与旧系统一致。
 */
public final class ProductLinks {

    private static final Map<String, String> SITE_DOMAINS = Map.of(
            "U", "www.amazon.com",
            "M", "www.amazon.com.mx",
            "G", "www.amazon.de",
            "E", "www.amazon.co.uk",
            "C", "www.amazon.ca",
            "F", "www.amazon.fr",
            "I", "www.amazon.it",
            "S", "www.amazon.es",
            "A", "www.amazon.com.au",
            "J", "www.amazon.co.jp"
    );

    private ProductLinks() {
    }

    public static String siteDomain(String countryCode) {
        if (countryCode == null) {
            return "www.amazon.com";
        }
        return SITE_DOMAINS.getOrDefault(countryCode.trim().toUpperCase(), "www.amazon.com");
    }

    public static String buildProductLink(String countryCode, String asin) {
        if (asin == null || asin.trim().isEmpty()) {
            return "";
        }
        return "https://" + siteDomain(countryCode) + "/dp/" + asin.trim();
    }
}