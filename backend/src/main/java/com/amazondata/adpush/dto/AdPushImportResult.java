package com.amazondata.adpush.dto;

import java.util.List;
import java.util.Map;

/**
 * 广告推广导入结果。
 *
 * @param stats   统计指标（文件数、读取行数、聚合条数等）
 * @param errors  跳过/异常文件说明
 * @param message 汇总提示
 */
public record AdPushImportResult(Map<String, Object> stats, List<String> errors, String message) {
}
