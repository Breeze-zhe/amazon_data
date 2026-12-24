package com.amazondata.inventory.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 库存分析（断货预测）结果。
 *
 * @param summary       顶部卡片：总库存 / SKU 数量 / 可售库存 / 在途库存
 * @param categories    六个分类及数量
 * @param rows          列表行（已按分类/搜索/忽略过滤并排序）
 * @param ignoredCount  已忽略 SKU 数量
 * @param today         今天日期
 * @param nextWednesday 下一个周三（可下单日）
 * @param category      当前选中的分类
 */
public record InventoryAnalysis(Map<String, Object> summary,
                                List<Map<String, Object>> categories,
                                List<Map<String, Object>> rows,
                                @JsonProperty("ignored_count") int ignoredCount,
                                String today,
                                @JsonProperty("next_wednesday") String nextWednesday,
                                String category) {
}
