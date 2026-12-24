package com.amazondata.shipment.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 发运单信息分页结果。
 *
 * @param rows       发运单行
 * @param summary    顶部汇总指标
 * @param filters    可筛选的发运状态与关联周次
 * @param total      总条数
 * @param page       当前页
 * @param pageSize   每页条数
 * @param totalPages 总页数
 */
public record ShipmentPage(List<Map<String, Object>> rows,
                           Map<String, Object> summary,
                           Map<String, List<String>> filters,
                           long total,
                           int page,
                           @JsonProperty("page_size") int pageSize,
                           @JsonProperty("total_pages") long totalPages) {
}
