package com.amazondata.settings.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 基础设置列表分页结果。
 */
public record SettingsPage(List<Map<String, Object>> rows,
                           long total,
                           int page,
                           @JsonProperty("page_size") int pageSize,
                           @JsonProperty("total_pages") long totalPages) {
}