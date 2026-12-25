package com.amazondata.inventory.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

/**
 * 库存基础概览 · 核心库存 KPI 行（按运营 / 区域分组，或总计行）。
 *
 * <p>口径（均为最近一次导入日期的库存快照）：
 * <ul>
 *   <li>库龄90以上数量 = 91-180 + 181-270 + 271-365 + 365以上(非美英欧) + 366-455(美英欧) + 456以上(美英欧)；</li>
 *   <li>库龄90+库存金额 = 库龄90以上数量 × 采购成本；</li>
 *   <li>库龄90+金额占比 = 库龄90+库存金额 ÷ 在库库存金额；</li>
 *   <li>冗余库存数量 = 181-270 + 271-365 + 365以上(非美英欧) + 366-455(美英欧) + 456以上(美英欧)；</li>
 *   <li>冗余库存金额 = 冗余库存数量 × 采购成本；</li>
 *   <li>冗余金额占比 = 冗余库存金额 ÷ 在库库存金额；</li>
 *   <li>在库库存金额 = 在库 × 采购成本。</li>
 * </ul>
 * 占比为百分数（如 30.31 表示 30.31%），分母为 0 时取 0。</p>
 *
 * @param name          分组名（运营人员 / 区域）或「总计」
 * @param qty90         库龄90以上数量
 * @param amount90      库龄90+库存金额
 * @param ratio90       库龄90+金额占比（%）
 * @param redundantQty  冗余库存数量
 * @param redundantAmount 冗余库存金额
 * @param redundantRatio  冗余金额占比（%）
 * @param inStockAmount 在库库存金额
 */
public record InventoryKpiRow(@JsonProperty("name") String name,
                              @JsonProperty("qty90") long qty90,
                              @JsonProperty("amount90") BigDecimal amount90,
                              @JsonProperty("ratio90") BigDecimal ratio90,
                              @JsonProperty("redundant_qty") long redundantQty,
                              @JsonProperty("redundant_amount") BigDecimal redundantAmount,
                              @JsonProperty("redundant_ratio") BigDecimal redundantRatio,
                              @JsonProperty("in_stock_amount") BigDecimal inStockAmount) {
}
