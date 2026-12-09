package com.amazondata.user.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 用户管理分页结果：每行附带角色列表。
 */
public record UserPage(List<Map<String, Object>> rows,
                       long total,
                       int page,
                       @JsonProperty("page_size") int pageSize,
                       @JsonProperty("total_pages") long totalPages) {
}