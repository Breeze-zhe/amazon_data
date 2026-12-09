package com.amazondata.basic.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 基本信息 Excel 同步结果。
 */
public record RefreshResult(Map<String, Object> stats,
                            @JsonProperty("unmapped_headers") List<String> unmappedHeaders,
                            String message) {
}