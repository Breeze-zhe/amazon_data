package com.amazondata.todo.dto;

import java.util.List;
import java.util.Map;

/**
 * 待办事项列表（不分页，字段名与旧接口一致）。
 */
public record TodoPage(List<Map<String, Object>> rows, long total, String metric) {
}