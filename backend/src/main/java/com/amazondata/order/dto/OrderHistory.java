package com.amazondata.order.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 单个商品的订单趋势（订单柱状图）。
 */
public record OrderHistory(@JsonProperty("asin_country") String asinCountry,
                           @JsonProperty("start_date") String startDate,
                           @JsonProperty("end_date") String endDate,
                           @JsonProperty("total_orders") long totalOrders,
                           List<Map<String, Object>> points) {
}