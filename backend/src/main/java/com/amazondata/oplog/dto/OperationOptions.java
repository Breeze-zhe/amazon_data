package com.amazondata.oplog.dto;

import java.util.List;
import java.util.Map;

/**
 * 商品操作日志表单选项：操作类型标签与可选商品。
 */
public record OperationOptions(List<Map<String, Object>> types, List<Map<String, Object>> products) {
}