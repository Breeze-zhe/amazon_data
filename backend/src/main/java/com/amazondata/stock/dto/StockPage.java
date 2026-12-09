package com.amazondata.stock.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 库存跟进分页结果。
 */
public record StockPage(List<Map<String, Object>> rows,
                        Map<String, Long> summary,
                        String metric,
                        long total,
                        int page,
                        @JsonProperty("page_size") int pageSize,
                        @JsonProperty("total_pages") long totalPages,
                        String date) {
}