package com.amazondata.stock.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 库存 Excel 导入结果。
 */
public record StockImportResult(Map<String, Object> stats,
                                 @JsonProperty("missing_headers") List<String> missingHeaders,
                                 @JsonProperty("import_date") String importDate,
                                 String message) {
}