package com.amazondata.order.dto;

import java.util.List;
import java.util.Map;

/**
 * 订单列表筛选项与导入结果。
 */
public record OrderFilters(List<String> operations, List<String> sites) {
}