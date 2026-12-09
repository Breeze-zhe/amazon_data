package com.amazondata.order.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 订单列表分页结果（30 天视图）。
 */
public record OrderPage(List<Map<String, Object>> rows,
                        List<String> dates,
                        @JsonProperty("latest_day") String latestDay,
                        long total,
                        int page,
                        @JsonProperty("page_size") int pageSize,
                        @JsonProperty("total_pages") long totalPages) {
}