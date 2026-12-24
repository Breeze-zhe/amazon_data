package com.amazondata.shipment.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 发运单导入结果。
 */
public record ShipmentImportResult(Map<String, Object> stats,
                                   @JsonProperty("missing_headers") List<String> missingHeaders,
                                   String message) {
}
