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
 * @param thisWeekSales   本周（周一至今日）销售额（USD）
 * @param lastWeekSales   上周（上周一至上周日）销售额（USD）
 * @param lastMonthSales  上月（上月1日至月末）销售额（USD）
 * @param thisMonthSales  本月（本月1日至今日）销售额（USD）
 * @param thisWeekRange   本周区间文案（MM-dd ~ MM-dd）
 * @param lastWeekRange   上周区间文案（MM-dd ~ MM-dd）
 * @param lastMonthRange  上月区间文案（MM-dd ~ MM-dd）
 * @param thisMonthRange  本月区间文案（MM-dd ~ MM-dd）
 */
public record OrderOverview(@JsonProperty("yesterday") String yesterday,
                            @JsonProperty("yesterday_orders") long yesterdayOrders,
                            @JsonProperty("yesterday_sales") BigDecimal yesterdaySales,
                            @JsonProperty("latest_day") String latestDay,
                            @JsonProperty("start_date") String startDate,
                            @JsonProperty("end_date") String endDate,
                            @JsonProperty("total_orders") long totalOrders,
                            List<Map<String, Object>> points,
                            @JsonProperty("this_week_sales") BigDecimal thisWeekSales,
                            @JsonProperty("last_week_sales") BigDecimal lastWeekSales,
                            @JsonProperty("last_month_sales") BigDecimal lastMonthSales,
                            @JsonProperty("this_month_sales") BigDecimal thisMonthSales,
                            @JsonProperty("this_week_range") String thisWeekRange,
                            @JsonProperty("last_week_range") String lastWeekRange,
                            @JsonProperty("last_month_range") String lastMonthRange,
                            @JsonProperty("this_month_range") String thisMonthRange) {
}
