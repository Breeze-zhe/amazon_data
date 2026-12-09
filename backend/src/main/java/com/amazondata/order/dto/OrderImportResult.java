package com.amazondata.order.dto;

import java.util.Map;

/**
 * 订单导入统计。
 */
public record OrderImportResult(Map<String, Object> stats) {
}