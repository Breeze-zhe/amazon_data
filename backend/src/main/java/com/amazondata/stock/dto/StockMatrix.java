package com.amazondata.stock.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 备货看板：SKU × 周 的矩阵视图。
 *
 * <p>每行是一个 SKU 的固定属性（sellerSku / asin / productName 等），
 * 加上按周展开的指标单元格 {@link #weeks}。</p>
 *
 * @param weekLabels 周列标签，降序（最新周在左），如 [2026W51, 2026W50, ...]
 * @param weeks      每周的元信息（标签 + 备货日期），与 rows 里的 weekly 键对应
 * @param summary    顶部汇总指标
 * @param rows       矩阵行
 * @param total      SKU 总数（分页用）
 * @param page       当前页
 * @param pageSize   每页条数
 * @param totalPages 总页数
 */
public record StockMatrix(@JsonProperty("week_labels") List<String> weekLabels,
                          List<Map<String, Object>> weeks,
                          Map<String, Object> summary,
                          List<Map<String, Object>> rows,
                          long total,
                          int page,
                          @JsonProperty("page_size") int pageSize,
                          @JsonProperty("total_pages") long totalPages) {
}
