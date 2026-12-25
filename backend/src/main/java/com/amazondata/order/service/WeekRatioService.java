package com.amazondata.order.service;

import com.amazondata.order.dto.WeekRatioSummary;
import com.amazondata.order.dto.WeekRatioTable;

import java.time.LocalDate;
import java.util.Map;

/**
 * 数据概览 · 产品订单数周环比：
 * <ul>
 *   <li>顶部 4 个卡片为实时查询（按自然周对订单量分桶）；</li>
 *   <li>下方增长前十 / 下降前十两张表由每日定时任务（以及订单导入后）写入
 *       amz_task_week_growth / amz_task_week_decline，页面查询直接读表。</li>
 * </ul>
 */
public interface WeekRatioService {

    /** 实时查询：最近 4 个自然周销量及 4 个顶部卡片数值。 */
    WeekRatioSummary summary();

    /** 查询周环比增长/下降前十表（读 amz_task_week_* 结果表，当周无数据时自动补算一次）。 */
    WeekRatioTable products(String direction);

    /** 计算并写入指定日期所在自然周的 4 周销量与增长/下降前十表。 */
    Map<String, Object> refreshWeek(LocalDate day);

    /** 刷新当前自然周（定时任务与订单导入后调用）。 */
    void refreshCurrentWeek();
}
