package com.amazondata.adpush.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 广告监控筛选项元数据：有数据的周期范围、币种与广告组合。
 */
public record AdMonitorMeta(
        @JsonProperty("min_period") String minPeriod,
        @JsonProperty("max_period") String maxPeriod,
        List<String> currencies,
        List<String> portfolios,
        @JsonProperty("default_currency") String defaultCurrency) {
}
