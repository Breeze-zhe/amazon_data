package com.amazondata.oplog.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 商品操作日志分页结果。
 */
public record OperationLogPage(List<Map<String, Object>> rows,
                               long total,
                               int page,
                               @JsonProperty("page_size") int pageSize,
                               @JsonProperty("total_pages") long totalPages) {
}