package com.amazondata.adpush.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 单个产品（ASIN + 国家/地区）的广告组明细分页列表。
 */
public record AdGroupPage(
        List<Map<String, Object>> rows,
        long total,
        int page,
        @JsonProperty("page_size") int pageSize,
        @JsonProperty("total_pages") long totalPages) {
}
