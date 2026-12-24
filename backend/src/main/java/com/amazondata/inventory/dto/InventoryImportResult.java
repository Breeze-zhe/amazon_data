package com.amazondata.inventory.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 库存列表导入结果。
 */
public record InventoryImportResult(Map<String, Object> stats,
                                    @JsonProperty("missing_headers") List<String> missingHeaders,
                                    String message) {
}
