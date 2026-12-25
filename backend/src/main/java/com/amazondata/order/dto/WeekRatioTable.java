package com.amazondata.order.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 数据概览 · 产品订单数周环比表格（增长前十 / 下降前十），直接读取定时任务结果表。
 *
 * @param weekLabel       统计周（ISO 周，如 2026W52）
 * @param prevWeekLabel   对比周（上一周）
 * @param prev2WeekLabel  上上周
 * @param prev3WeekLabel  上上上周
 * @param direction       growth / decline
 * @param statDate        本次计算日期
 * @param items           明细行：{rank_no, product_name, link, operation, cur_qty, prev_qty,
 *                        prev2_qty, prev3_qty, diff_qty, stat_date}
 */
public record WeekRatioTable(@JsonProperty("week_label") String weekLabel,
                             @JsonProperty("prev_week_label") String prevWeekLabel,
                             @JsonProperty("prev2_week_label") String prev2WeekLabel,
                             @JsonProperty("prev3_week_label") String prev3WeekLabel,
                             @JsonProperty("direction") String direction,
                             @JsonProperty("stat_date") String statDate,
                             List<Map<String, Object>> items) {
}
