package com.amazondata.basic.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 基本信息分页结果（字段名沿用旧接口的 snake_case）。
 */
public record BasicInfoPage(List<Map<String, Object>> rows,
                            long total,
                            int page,
                            @JsonProperty("page_size") int pageSize,
                            @JsonProperty("total_pages") long totalPages,
                            String metric,
                            Map<String, Long> summary) {
}