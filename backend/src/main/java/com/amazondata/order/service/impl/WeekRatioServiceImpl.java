package com.amazondata.order.service.impl;

import com.amazondata.common.RowValues;
import com.amazondata.order.dto.WeekRatioCard;
import com.amazondata.order.dto.WeekRatioSummary;
import com.amazondata.order.dto.WeekRatioTable;
import com.amazondata.order.mapper.OrderMapper;
import com.amazondata.order.service.WeekRatioService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.IsoFields;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 产品订单数周环比：自然周按周一至周日划分，周标签按 ISO 周存储（如 2026W52）。
 */
@Service
public class WeekRatioServiceImpl implements WeekRatioService {

    private static final Logger log = LoggerFactory.getLogger(WeekRatioServiceImpl.class);
    private static final int TOP_N = 10;
    private static final String TABLE_GROWTH = "amz_task_week_growth";
    private static final String TABLE_DECLINE = "amz_task_week_decline";

    private final OrderMapper mapper;
    private final JdbcTemplate jdbcTemplate;
    /** 自身代理引用：确保类内调用 refreshWeek 也走 @Transactional 代理（DELETE + INSERT 原子） */
    private final ObjectProvider<WeekRatioServiceImpl> selfProvider;

    public WeekRatioServiceImpl(OrderMapper mapper, JdbcTemplate jdbcTemplate,
                                ObjectProvider<WeekRatioServiceImpl> selfProvider) {
        this.mapper = mapper;
        this.jdbcTemplate = jdbcTemplate;
        this.selfProvider = selfProvider;
    }

    /** 通过 Spring 代理刷新指定日期所在周的结果表 */
    private void refreshViaProxy(LocalDate day) {
        selfProvider.getObject().refreshWeek(day);
    }

    // ----------------------------- 周工具 -----------------------------

    private static LocalDate monday(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /** ISO 周标签，如 2026W52（周数补零两位） */
    static String weekLabel(LocalDate day) {
        LocalDate monday = monday(day);
        int year = monday.get(IsoFields.WEEK_BASED_YEAR);
        int week = monday.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
        return String.format("%dW%02d", year, week);
    }

    // ----------------------------- 实时汇总 -----------------------------

    @Override
    public WeekRatioSummary summary() {
        LocalDate today = LocalDate.now();
        LocalDate w0Start = monday(today);
        LocalDate w3Start = w0Start.minusWeeks(3);

        Map<String, Integer> daily = new LinkedHashMap<>();
        for (Map<String, Object> record : mapper.selectDailyTotals(w3Start, today)) {
            Object day = record.get("order_day");
            if (day == null) continue;
            daily.put(String.valueOf(RowValues.serialize(day)), RowValues.intValue(record.get("quantity"), 0));
        }

        List<LocalDate> starts = new ArrayList<>();
        for (int i = 3; i >= 0; i--) {
            starts.add(w0Start.minusWeeks(i));
        }
        long[] qty = new long[4];
        List<Map<String, Object>> weeks = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            LocalDate start = starts.get(i);
            LocalDate end = start.plusDays(6);
            long sum = 0;
            for (LocalDate d = start; !d.isAfter(end) && !d.isAfter(today); d = d.plusDays(1)) {
                sum += daily.getOrDefault(d.toString(), 0);
            }
            qty[i] = sum;
            Map<String, Object> week = new LinkedHashMap<>();
            week.put("label", weekLabel(start));
            week.put("start", start.toString());
            week.put("end", end.toString());
            week.put("qty", sum);
            weeks.add(week);
        }

        // starts 从旧到新排列：starts[0]=三周前 ... starts[3]=本周
        String l0 = weekLabel(starts.get(3));
        String l1 = weekLabel(starts.get(2));
        String l2 = weekLabel(starts.get(1));
        String l3 = weekLabel(starts.get(0));

        List<WeekRatioCard> cards = new ArrayList<>();
        cards.add(new WeekRatioCard("this_vs_last", "本周和上周环比", qty[3] - qty[2], l0, l1,
                l0 + " 对比 " + l1));
        cards.add(new WeekRatioCard("last_vs_prev", "上周和上上周环比", qty[2] - qty[1], l1, l2,
                l1 + " 对比 " + l2));
        cards.add(new WeekRatioCard("prev_vs_prev2", "上上周和上上上周环比", qty[1] - qty[0], l2, l3,
                l2 + " 对比 " + l3));
        cards.add(new WeekRatioCard("this_qty", "本周销量", qty[3], l0, "", l0 + " 销量（截至 " + today + "）"));

        return new WeekRatioSummary(today.toString(), weeks, cards);
    }

    // ----------------------------- 前十表查询 -----------------------------

    @Override
    public WeekRatioTable products(String direction) {
        String dir = "decline".equalsIgnoreCase(direction) ? "decline" : "growth";
        String table = "decline".equals(dir) ? TABLE_DECLINE : TABLE_GROWTH;
        LocalDate today = LocalDate.now();
        String l0 = weekLabel(today);
        String l1 = weekLabel(today.minusWeeks(1));
        String l2 = weekLabel(today.minusWeeks(2));
        String l3 = weekLabel(today.minusWeeks(3));

        // 当周结果表尚无数据（定时任务未跑/跨周首日）时自动补算一次，其余情况直接读表
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM `" + table + "` WHERE `week_label` = ? AND `prev_week_label` = ?",
                Integer.class, l0, l1);
        if (count == null || count == 0) {
            Integer other = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM `" + ("decline".equals(dir) ? TABLE_GROWTH : TABLE_DECLINE)
                            + "` WHERE `week_label` = ? AND `prev_week_label` = ?",
                    Integer.class, l0, l1);
            if (other == null || other == 0) {
                refreshViaProxy(today);
            }
        }

        List<Map<String, Object>> items = jdbcTemplate.queryForList(
                "SELECT `rank_no`, `product_name`, `link`, `operation`, `cur_qty`, `prev_qty`, `prev2_qty`,"
                        + " `prev3_qty`, `diff_qty`, `week_label`, `prev_week_label`, `prev2_week_label`,"
                        + " `prev3_week_label`, DATE_FORMAT(`stat_date`, '%Y-%m-%d') AS `stat_date`"
                        + " FROM `" + table + "` WHERE `week_label` = ? AND `prev_week_label` = ?"
                        + " ORDER BY `rank_no` ASC",
                l0, l1);
        String statDate = items.isEmpty() ? null : RowValues.text(items.get(0).get("stat_date"));
        return new WeekRatioTable(l0, l1, l2, l3, dir, statDate, items);
    }

    // ----------------------------- 计算并写入结果表 -----------------------------

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> refreshWeek(LocalDate day) {
        LocalDate w0s = monday(day);
        LocalDate w0e = w0s.plusDays(6);
        LocalDate w1s = w0s.minusWeeks(1);
        LocalDate w1e = w1s.plusDays(6);
        LocalDate w2s = w0s.minusWeeks(2);
        LocalDate w2e = w2s.plusDays(6);
        LocalDate w3s = w0s.minusWeeks(3);
        LocalDate w3e = w3s.plusDays(6);

        String l0 = weekLabel(w0s);
        String l1 = weekLabel(w1s);
        String l2 = weekLabel(w2s);
        String l3 = weekLabel(w3s);

        List<Map<String, Object>> raw = mapper.selectProductWeekTotals(w3s, w3e, w2s, w2e, w1s, w1e, w0s, w0e);
        List<ProductWeekRow> rows = new ArrayList<>();
        for (Map<String, Object> record : raw) {
            String name = RowValues.text(record.get("product_name"));
            if (name.isEmpty()) continue;
            int w3 = RowValues.intValue(record.get("w3_qty"), 0);
            int w2 = RowValues.intValue(record.get("w2_qty"), 0);
            int w1 = RowValues.intValue(record.get("w1_qty"), 0);
            int w0 = RowValues.intValue(record.get("w0_qty"), 0);
            rows.add(new ProductWeekRow(name, RowValues.text(record.get("link")),
                    RowValues.text(record.get("operation")), w3, w2, w1, w0, w0 - w1));
        }

        List<ProductWeekRow> growth = new ArrayList<>();
        List<ProductWeekRow> decline = new ArrayList<>();
        for (ProductWeekRow row : rows) {
            if (row.diff > 0) growth.add(row);
            else if (row.diff < 0) decline.add(row);
        }
        // 增长最多在前；下降最多（最负）在前；并列时销量大者优先
        growth.sort(Comparator.comparingInt((ProductWeekRow r) -> r.diff).reversed()
                .thenComparing(Comparator.comparingInt((ProductWeekRow r) -> r.curQty).reversed())
                .thenComparing(r -> r.name));
        decline.sort(Comparator.comparingInt((ProductWeekRow r) -> r.diff)
                .thenComparing(Comparator.comparingInt((ProductWeekRow r) -> r.prevQty).reversed())
                .thenComparing(r -> r.name));
        if (growth.size() > TOP_N) growth = growth.subList(0, TOP_N);
        if (decline.size() > TOP_N) decline = decline.subList(0, TOP_N);

        store(TABLE_GROWTH, growth, l0, l1, l2, l3, day);
        store(TABLE_DECLINE, decline, l0, l1, l2, l3, day);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("week_label", l0);
        result.put("prev_week_label", l1);
        result.put("stat_date", day.toString());
        result.put("growth_rows", growth.size());
        result.put("decline_rows", decline.size());
        log.info("周环比结果表已刷新：{} 对比 {}，增长 {} 行，下降 {} 行（{}）", l0, l1, growth.size(), decline.size(), day);
        return result;
    }

    private void store(String table, List<ProductWeekRow> list, String l0, String l1, String l2, String l3,
                       LocalDate statDate) {
        jdbcTemplate.update("DELETE FROM `" + table + "` WHERE `week_label` = ? AND `prev_week_label` = ?", l0, l1);
        int rank = 1;
        for (ProductWeekRow row : list) {
            jdbcTemplate.update(
                    "INSERT INTO `" + table + "` (`week_label`, `prev_week_label`, `prev2_week_label`,"
                            + " `prev3_week_label`, `rank_no`, `product_name`, `link`, `operation`,"
                            + " `cur_qty`, `prev_qty`, `prev2_qty`, `prev3_qty`, `diff_qty`, `stat_date`)"
                            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    l0, l1, l2, l3, rank++, row.name,
                    row.link.isEmpty() ? null : row.link,
                    row.operation.isEmpty() ? null : row.operation,
                    row.curQty, row.prevQty, row.prev2Qty, row.prev3Qty, row.diff, statDate);
        }
    }

    @Override
    public void refreshCurrentWeek() {
        refreshViaProxy(LocalDate.now());
    }

    /** 每日定时刷新当周结果表（00:10 执行）；跨周后旧周数据保留供回溯。 */
    @Scheduled(cron = "0 10 0 * * ?")
    public void dailyRefresh() {
        try {
            refreshViaProxy(LocalDate.now());
        } catch (Exception ex) {
            log.warn("每日周环比定时任务执行失败：{}", ex.getMessage(), ex);
        }
    }

    private static final class ProductWeekRow {
        final String name;
        final String link;
        final String operation;
        final int prev3Qty;
        final int prev2Qty;
        final int prevQty;
        final int curQty;
        final int diff;

        ProductWeekRow(String name, String link, String operation, int prev3Qty, int prev2Qty, int prevQty,
                       int curQty, int diff) {
            this.name = name;
            this.link = link;
            this.operation = operation;
            this.prev3Qty = prev3Qty;
            this.prev2Qty = prev2Qty;
            this.prevQty = prevQty;
            this.curQty = curQty;
            this.diff = diff;
        }
    }
}
