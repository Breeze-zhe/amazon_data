package com.amazondata.adpush.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 广告监控（产品/基本链接维度）：顶部汇总 + 趋势 + 产品广告明细分页。
 */
public record AdMonitorDashboard(
        Map<String, Object> summary,
        List<Map<String, Object>> trend,
        List<Map<String, Object>> rows,
        long total,
        int page,
        @JsonProperty("page_size") int pageSize,
        @JsonProperty("total_pages") long totalPages) {
}
