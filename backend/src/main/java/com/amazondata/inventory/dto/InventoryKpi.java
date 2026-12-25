package com.amazondata.inventory.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 库存基础概览 · 核心库存 KPI 结果（一张表一个接口）。
 *
 * @param importDate 统计的库存导入日期（最近一次快照，yyyy-MM-dd）
 * @param operation  当前生效的运营筛选（空串表示全部）
 * @param rows       分组行（运营维度 或 区域维度）
 * @param total      总计行
 */
public record InventoryKpi(@JsonProperty("import_date") String importDate,
                           @JsonProperty("operation") String operation,
                           @JsonProperty("rows") List<InventoryKpiRow> rows,
                           @JsonProperty("total") InventoryKpiRow total) {
}
