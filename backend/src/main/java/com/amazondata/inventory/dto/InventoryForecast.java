package com.amazondata.inventory.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 库存预测（点击「查看预测」弹窗）。
 *
 * @param summary     头部指标：SKU 信息、在库/在途、近30天销量、月销使用值、预测天数、预计售罄、无库存天数等
 * @param transitDays 在途时长：{sea, air}
 * @param alerts      预警文案（断货、库龄90天等）
 * @param batches     批次明细（在库批次 + 在途批次）
 * @param series      逐日序列（预测天数 + 1 个点）：{date, total, remaining[]}，remaining 与 batches 顺序一致
 */
public record InventoryForecast(Map<String, Object> summary,
                                @JsonProperty("transit_days") Map<String, Object> transitDays,
                                List<Map<String, Object>> alerts,
                                List<Map<String, Object>> batches,
                                List<Map<String, Object>> series) {
}
