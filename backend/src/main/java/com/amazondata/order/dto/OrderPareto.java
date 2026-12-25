package com.amazondata.order.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 数据概览 · 产品帕累托：区间内各产品销售额（订单量 × 基本信息表价格）降序排列及累计占比。
 *
 * <p>产品名取基本信息表（amazon_data.name），订单按 asin_site 关联；未匹配到基本信息的订单按订单产品名兜底。
 * 仅返回销售额大于 0 的产品。</p>
 *
 * @param start        区间开始日（含）
 * @param end          区间结束日（含）
 * @param totalSales   区间销售额合计（USD）
 * @param totalOrders  区间订单量合计
 * @param productCount 产品数
 * @param items        产品明细，元素为 {product, sales, orders, share, cumulative}
 *                     （share 为单项占比 %，cumulative 为累计占比 %）
 */
public record OrderPareto(@JsonProperty("start") String start,
                          @JsonProperty("end") String end,
                          @JsonProperty("total_sales") BigDecimal totalSales,
                          @JsonProperty("total_orders") long totalOrders,
                          @JsonProperty("product_count") int productCount,
                          List<Map<String, Object>> items) {
}
