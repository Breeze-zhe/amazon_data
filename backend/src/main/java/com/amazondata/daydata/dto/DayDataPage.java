package com.amazondata.daydata.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 日数据分页结果。
 *
 * @param date       实际展示的日期（请求未指定时取库里最新一天）
 * @param latestDate 库里最新一天，供前端提示
 */
public record DayDataPage(List<Map<String, Object>> rows,
                          Map<String, Integer> summary,
                          String metric,
                          @JsonProperty("tag_definitions") Map<String, Map<String, String>> tagDefinitions,
                          long total,
                          int page,
                          @JsonProperty("page_size") int pageSize,
                          @JsonProperty("total_pages") long totalPages,
                          String date,
                          @JsonProperty("latest_date") String latestDate) {
}