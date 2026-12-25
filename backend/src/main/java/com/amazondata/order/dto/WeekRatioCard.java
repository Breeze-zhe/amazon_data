package com.amazondata.order.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 数据概览 · 周度环比顶部卡片。
 *
 * @param key            卡片标识：this_vs_last / last_vs_prev / prev_vs_prev2 / this_qty
 * @param title          卡片标题
 * @param value          数值（环比为差值，销量为总量）
 * @param weekLabel      统计周（ISO 周，如 2026W52）
 * @param prevWeekLabel  对比周（可能为空）
 * @param hint           补充说明（如周区间）
 */
public record WeekRatioCard(@JsonProperty("key") String key,
                            @JsonProperty("title") String title,
                            @JsonProperty("value") long value,
                            @JsonProperty("week_label") String weekLabel,
                            @JsonProperty("prev_week_label") String prevWeekLabel,
                            @JsonProperty("hint") String hint) {
}
