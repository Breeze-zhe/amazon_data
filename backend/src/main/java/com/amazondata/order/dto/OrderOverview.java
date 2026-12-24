package com.amazondata.order.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 数据概览用的订单汇总：昨日订单量/销售额 + 最近 30 天每日订单量与销售额。
 *
 * <p>「订单量」按 package_count 求和（每条记录已按 ASIN 拆分、包裹数固定为 1），
 * 与订单列表页的日订单量口径保持一致；「销售额」= 订单量 × 基本信息表对应链接价格（USD），
 * 订单按 asin_site 匹配 amazon_data.asin_site。</p>
 *
 * @param yesterday       昨日日期（yyyy-MM-dd），无数据时为 null
 * @param yesterdayOrders 昨日订单量
 * @param yesterdaySales  昨日销售额（USD）
 * @param latestDay       库中最新有订单的日期，用于提示数据是否过期
 * @param startDate       柱状图区间起始日（含）
 * @param endDate         柱状图区间结束日（含）
 * @param totalOrders     区间内订单总量
 * @param points          每日明细，元素为 {date, orders, sales}
 */
public record OrderOverview(@JsonProperty("yesterday") String yesterday,
                            @JsonProperty("yesterday_orders") long yesterdayOrders,
                            @JsonProperty("yesterday_sales") BigDecimal yesterdaySales,
                            @JsonProperty("latest_day") String latestDay,
                            @JsonProperty("start_date") String startDate,
                            @JsonProperty("end_date") String endDate,
                            @JsonProperty("total_orders") long totalOrders,
                            List<Map<String, Object>> points) {
}
