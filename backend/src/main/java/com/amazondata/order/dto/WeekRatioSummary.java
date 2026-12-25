package com.amazondata.order.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 数据概览 · 周度环比实时汇总：最近 4 个自然周的销量 + 顶部 4 个卡片。
 *
 * @param today 当天日期
 * @param weeks 最近 4 个自然周（从旧到新），元素为 {label, start, end, qty}
 * @param cards 顶部卡片：本周和上周环比 / 上周和上上周环比 / 上上周和上上上周环比 / 本周销量
 */
public record WeekRatioSummary(@JsonProperty("today") String today,
                               @JsonProperty("weeks") List<Map<String, Object>> weeks,
                               @JsonProperty("cards") List<WeekRatioCard> cards) {
}
