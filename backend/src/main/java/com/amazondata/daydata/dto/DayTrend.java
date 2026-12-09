package com.amazondata.daydata.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 单商品近 N 天趋势。
 */
public record DayTrend(long dataId,
                       @JsonProperty("start_date") String startDate,
                       @JsonProperty("end_date") String endDate,
                       List<Map<String, Object>> points) {
}