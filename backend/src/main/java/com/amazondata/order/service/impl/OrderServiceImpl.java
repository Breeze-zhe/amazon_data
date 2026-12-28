package com.amazondata.order.service.impl;

import com.amazondata.auth.CurrentUser;
import com.amazondata.common.BizException;
import com.amazondata.common.DynamicSql;
import com.amazondata.common.ExcelSupport;
import com.amazondata.common.RowValues;
import com.amazondata.config.AmazonProperties;
import com.amazondata.order.dto.OrderFilters;
import com.amazondata.order.dto.OrderHistory;
import com.amazondata.order.dto.OrderImportResult;
import com.amazondata.order.dto.OrderOverview;
import com.amazondata.order.dto.OrderPage;
import com.amazondata.order.dto.OrderPareto;
import com.amazondata.order.importer.OrderExcelParser;
import com.amazondata.order.mapper.OrderMapper;
import com.amazondata.order.service.OrderService;
import com.amazondata.order.service.WeekRatioService;
import org.apache.poi.ss.usermodel.Workbook;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class OrderServiceImpl implements OrderService {

    private static final int WINDOW_DAYS = 30;
    /** 日期区间最长跨度（含首尾），防止一次聚合跨度过大 */
    private static final int MAX_RANGE_DAYS = 366;
    /** 产品帕累托缓存：key = "start|end"，订单导入（更新）后清空 */
    private final Map<String, OrderPareto> paretoCache = new ConcurrentHashMap<>();

    private final OrderMapper mapper;
    private final OrderExcelParser parser;
    private final AmazonProperties properties;
    private final JdbcTemplate jdbcTemplate;
    private final WeekRatioService weekRatioService;

    public OrderServiceImpl(OrderMapper mapper, OrderExcelParser parser, AmazonProperties properties,
                            JdbcTemplate jdbcTemplate, WeekRatioService weekRatioService) {
        this.mapper = mapper;
        this.parser = parser;
        this.properties = properties;
        this.jdbcTemplate = jdbcTemplate;
        this.weekRatioService = weekRatioService;
    }

    @Override
    public OrderPage page(int page, int pageSize, String operation, String asin, String countryName) {
        int current = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), 200);
        String normalizedOperation = trim(operation);
        String normalizedAsin = trim(asin);
        String normalizedCountry = trim(countryName);

        LocalDate latest = mapper.selectLatestOrderDay();
        List<String> dates = orderDates(latest);
        String scope = CurrentUser.operationScope();
        long total = mapper.countProducts(normalizedOperation, normalizedAsin, normalizedCountry, scope);
        List<Map<String, Object>> products = total == 0 || dates.isEmpty()
                ? List.of()
                : mapper.selectProducts(normalizedOperation, normalizedAsin, normalizedCountry, scope,
                        LocalDate.parse(dates.get(0)), size, (current - 1) * size);

        List<String> keys = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Map<String, Object> product : products) {
            String key = RowValues.text(product.get("asin_country"));
            if (!key.isEmpty() && seen.add(key)) {
                keys.add(key);
            }
        }

        Map<String, Integer> daily = new LinkedHashMap<>();
        Map<String, List<Map<String, Object>>> operations = new LinkedHashMap<>();
        if (!dates.isEmpty() && !keys.isEmpty()) {
            LocalDate start = LocalDate.parse(dates.get(dates.size() - 1));
            LocalDate end = LocalDate.parse(dates.get(0));
            for (Map<String, Object> record : mapper.selectDaily(keys, start, end)) {
                daily.put(RowValues.text(record.get("asin_country")) + "|" + dateText(record.get("order_day")),
                        RowValues.intValue(record.get("quantity"), 0));
            }
            for (Map<String, Object> record : mapper.selectOperations(keys, start, end)) {
                String key = RowValues.text(record.get("asin_country")) + "|" + dateText(record.get("operate_date"));
                Map<String, Object> operationItem = new LinkedHashMap<>();
                operationItem.put("operation_type", RowValues.text(record.get("operation_type")));
                operationItem.put("remark", RowValues.text(record.get("remark")));
                operations.computeIfAbsent(key, ignored -> new ArrayList<>()).add(operationItem);
            }
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> product : products) {
            Map<String, Object> row = new LinkedHashMap<>();
            String asinCountry = RowValues.text(product.get("asin_country"));
            row.put("id", RowValues.serialize(product.get("id")));
            row.put("name", RowValues.text(product.get("name")));
            row.put("operation", RowValues.text(product.get("operation")));
            row.put("country_name", RowValues.text(product.get("country_name")));
            row.put("picture", RowValues.text(product.get("picture")));
            row.put("asin", RowValues.text(product.get("asin")));
            row.put("asin_country", asinCountry);
            row.put("link", RowValues.text(product.get("link")));

            Map<String, Object> dailyOrders = new LinkedHashMap<>();
            int totalOrders = 0;
            for (String day : dates) {
                int quantity = daily.getOrDefault(asinCountry + "|" + day, 0);
                dailyOrders.put(day, quantity);
                totalOrders += quantity;
            }
            row.put("daily_orders", dailyOrders);

            Map<String, Object> dailyOperations = new LinkedHashMap<>();
            for (String day : dates) {
                List<Map<String, Object>> items = operations.get(asinCountry + "|" + day);
                if (items != null) {
                    dailyOperations.put(day, items);
                }
            }
            row.put("daily_operations", dailyOperations);
            row.put("total_orders", totalOrders);
            rows.add(row);
        }

        return new OrderPage(rows, dates, dates.isEmpty() ? null : dates.get(0), total, current, size,
                Math.max((total + size - 1) / size, 1));
    }

    @Override
    public OrderFilters filters() {
        return new OrderFilters(mapper.selectOperationFilters(CurrentUser.operationScope()),
                mapper.selectSiteFilters());
    }

    @Override
    public OrderHistory history(String asinCountry, String startText, String endText) {
        String key = trim(asinCountry);
        if (key.isEmpty() || key.length() > 512) {
            throw BizException.badRequest("请提供有效的 ASIN＋国家");
        }
        boolean hasStart = !trim(startText).isEmpty();
        boolean hasEnd = !trim(endText).isEmpty();
        if (hasStart != hasEnd) {
            throw BizException.badRequest("日期范围无效：请选择开始日期和结束日期");
        }

        String scope = CurrentUser.operationScope();
        if (scope != null && mapper.countScopedProducts(key, scope) == 0) {
            throw BizException.forbidden("没有该产品的数据权限");
        }

        LocalDate start = null;
        LocalDate end = null;
        try {
            if (hasStart) {
                start = LocalDate.parse(trim(startText));
                end = LocalDate.parse(trim(endText));
            }
        } catch (java.time.format.DateTimeParseException ex) {
            throw BizException.badRequest("日期范围无效：" + ex.getMessage());
        }
        if (start != null && end != null && start.isAfter(end)) {
            throw BizException.badRequest("日期范围无效：开始日期不能晚于结束日期");
        }

        if (start == null) {
            LocalDate latest = mapper.selectLatestOrderDay();
            if (latest != null) {
                end = latest;
                start = latest.minusDays(WINDOW_DAYS - 1L);
            }
        }

        List<Map<String, Object>> points = new ArrayList<>();
        if (start != null && end != null) {
            Map<String, Integer> daily = new LinkedHashMap<>();
            for (Map<String, Object> record : mapper.selectHistory(key, start, end)) {
                daily.put(dateText(record.get("order_day")), RowValues.intValue(record.get("quantity"), 0));
            }
            for (LocalDate day = start; !day.isAfter(end); day = day.plusDays(1)) {
                Map<String, Object> point = new LinkedHashMap<>();
                point.put("date", day.toString());
                point.put("quantity", daily.getOrDefault(day.toString(), 0));
                points.add(point);
            }
        }

        long totalOrders = points.stream().mapToLong(point -> ((Integer) point.get("quantity")).longValue()).sum();
        return new OrderHistory(key, start == null ? null : start.toString(),
                end == null ? null : end.toString(), totalOrders, points);
    }

    @Override
    public OrderOverview overview() {
        LocalDate today = LocalDate.now();
        // 「昨日」按自然日算，不依赖库里是否有数据：缺数据时返回 0，便于发现导入遗漏
        LocalDate yesterday = today.minusDays(1);
        LocalDate end = today;
        LocalDate start = today.minusDays(WINDOW_DAYS - 1L);

        // 自然周（周一为一周起点）与自然月区间
        LocalDate thisWeekStart = today.with(java.time.DayOfWeek.MONDAY);
        LocalDate lastWeekStart = thisWeekStart.minusWeeks(1);
        LocalDate lastWeekEnd = thisWeekStart.minusDays(1);
        LocalDate thisMonthStart = today.withDayOfMonth(1);
        LocalDate lastMonthStart = thisMonthStart.minusMonths(1);
        LocalDate lastMonthEnd = thisMonthStart.minusDays(1);
        // 查询区间需覆盖近30天柱状图与上月1日以来（含上周、本月）的全部日期
        LocalDate queryStart = lastMonthStart.isBefore(start) ? lastMonthStart : start;

        Map<String, Integer> daily = new LinkedHashMap<>();
        for (Map<String, Object> record : mapper.selectDailyTotals(queryStart, end)) {
            daily.put(dateText(record.get("order_day")), RowValues.intValue(record.get("quantity"), 0));
        }
        // 每日销售额（USD）= 订单量 × 基本信息表链接价格（按 asin_site 匹配）
        Map<String, java.math.BigDecimal> dailySales = new LinkedHashMap<>();
        for (Map<String, Object> record : mapper.selectDailySales(queryStart, end)) {
            java.math.BigDecimal sales = RowValues.decimal(RowValues.text(record.get("sales")));
            dailySales.put(dateText(record.get("order_day")),
                    (sales == null ? java.math.BigDecimal.ZERO : sales)
                            .setScale(2, java.math.RoundingMode.HALF_UP));
        }

        List<Map<String, Object>> points = new ArrayList<>();
        for (LocalDate day = start; !day.isAfter(end); day = day.plusDays(1)) {
            Map<String, Object> point = new LinkedHashMap<>();
            point.put("date", day.toString());
            point.put("orders", daily.getOrDefault(day.toString(), 0));
            point.put("sales", dailySales.getOrDefault(day.toString(), java.math.BigDecimal.ZERO));
            points.add(point);
        }
        long total = points.stream().mapToLong(point -> ((Integer) point.get("orders")).longValue()).sum();

        LocalDate latest = mapper.selectLatestOrderDay();
        return new OrderOverview(
                yesterday.toString(),
                daily.getOrDefault(yesterday.toString(), 0),
                dailySales.getOrDefault(yesterday.toString(), java.math.BigDecimal.ZERO),
                latest == null ? null : latest.toString(),
                start.toString(),
                end.toString(),
                total,
                points,
                sumSales(dailySales, thisWeekStart, today),
                sumSales(dailySales, lastWeekStart, lastWeekEnd),
                sumSales(dailySales, lastMonthStart, lastMonthEnd),
                sumSales(dailySales, thisMonthStart, today),
                rangeText(thisWeekStart, today),
                rangeText(lastWeekStart, lastWeekEnd),
                rangeText(lastMonthStart, lastMonthEnd),
                rangeText(thisMonthStart, today));
    }

    /** 汇总 [from, to] 区间内每日销售额。 */
    private static java.math.BigDecimal sumSales(Map<String, java.math.BigDecimal> dailySales,
                                                 LocalDate from, LocalDate to) {
        java.math.BigDecimal total = java.math.BigDecimal.ZERO;
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            total = total.add(dailySales.getOrDefault(day.toString(), java.math.BigDecimal.ZERO));
        }
        return total.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    private static final java.time.format.DateTimeFormatter RANGE_MD = java.time.format.DateTimeFormatter.ofPattern("MM-dd");

    private static String rangeText(LocalDate from, LocalDate to) {
        return from.format(RANGE_MD) + " ~ " + to.format(RANGE_MD);
    }

    @Override
    public OrderPareto pareto(String startDate, String endDate) {
        LocalDate today = LocalDate.now();
        LocalDate end = today;
        LocalDate start = today.minusDays(WINDOW_DAYS - 1L);
        try {
            if (!trim(startDate).isEmpty()) start = LocalDate.parse(trim(startDate));
            if (!trim(endDate).isEmpty()) end = LocalDate.parse(trim(endDate));
        } catch (java.time.format.DateTimeParseException ex) {
            throw BizException.badRequest("日期范围无效：" + ex.getMessage());
        }
        if (start.isAfter(end)) {
            throw BizException.badRequest("日期范围无效：开始日期不能晚于结束日期");
        }
        if (start.plusDays(MAX_RANGE_DAYS).isBefore(end)) {
            throw BizException.badRequest("日期范围无效：最多查询 " + MAX_RANGE_DAYS + " 天");
        }

        String key = start + "|" + end;
        OrderPareto cached = paretoCache.get(key);
        if (cached != null) {
            return cached;
        }

        List<Map<String, Object>> rows = mapper.selectParetoSales(start, end);
        java.math.BigDecimal totalSales = java.math.BigDecimal.ZERO;
        long totalOrders = 0;
        for (Map<String, Object> row : rows) {
            java.math.BigDecimal sales = RowValues.decimal(RowValues.text(row.get("sales")));
            totalSales = totalSales.add(sales == null ? java.math.BigDecimal.ZERO : sales);
            totalOrders += RowValues.intValue(row.get("orders"), 0);
        }

        List<Map<String, Object>> items = new ArrayList<>();
        java.math.BigDecimal running = java.math.BigDecimal.ZERO;
        for (Map<String, Object> row : rows) {
            java.math.BigDecimal sales = RowValues.decimal(RowValues.text(row.get("sales")));
            if (sales == null) sales = java.math.BigDecimal.ZERO;
            running = running.add(sales);
            java.math.BigDecimal share = totalSales.compareTo(java.math.BigDecimal.ZERO) > 0
                    ? sales.multiply(java.math.BigDecimal.valueOf(100))
                    .divide(totalSales, 4, java.math.RoundingMode.HALF_UP)
                    : java.math.BigDecimal.ZERO;
            java.math.BigDecimal cumulative = totalSales.compareTo(java.math.BigDecimal.ZERO) > 0
                    ? running.multiply(java.math.BigDecimal.valueOf(100))
                    .divide(totalSales, 4, java.math.RoundingMode.HALF_UP)
                    : java.math.BigDecimal.ZERO;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("product", RowValues.text(row.get("product")));
            item.put("sales", sales.setScale(2, java.math.RoundingMode.HALF_UP));
            item.put("orders", RowValues.intValue(row.get("orders"), 0));
            item.put("share", share.setScale(2, java.math.RoundingMode.HALF_UP));
            item.put("cumulative", cumulative.setScale(2, java.math.RoundingMode.HALF_UP));
            items.add(item);
        }

        OrderPareto result = new OrderPareto(
                start.toString(),
                end.toString(),
                totalSales.setScale(2, java.math.RoundingMode.HALF_UP),
                totalOrders,
                items.size(),
                items);
        // 首次计算后缓存；缓存条目过多时整体清空，避免任意区间组合无限增长
        if (paretoCache.size() >= 32) {
            paretoCache.clear();
        }
        paretoCache.put(key, result);
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderImportResult importExcel(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getOriginalFilename() == null
                || !file.getOriginalFilename().toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            throw BizException.badRequest("请选择 .xlsx 订单文件");
        }
        try (Workbook workbook = ExcelSupport.open(file.getInputStream())) {
            // 国家按账号末位字母确定（映射来自基本信息表 country → country_name），再按 ASIN + 国家关联订单
            OrderExcelParser.ParseOutcome outcome = parser.parse(workbook, countryByLetterLookup());
            // 逐条入库：不做分组聚合，保留每条订单的原始状态与数量，查询时再按 ASIN+日期汇总
            OrderImportResult result = new OrderImportResult(replaceOrders(outcome.records(), outcome.skippedCountryRows()));
            // 订单更新后清空产品帕累托缓存，下次请求重新计算再缓存
            paretoCache.clear();
            // 订单更新后重算当周周环比增长/下降前十结果表，保证概览读取到最新数据
            try {
                weekRatioService.refreshCurrentWeek();
            } catch (Exception ex) {
                // 结果表重算失败不影响导入结果；定时任务与查询时兜底补算会再次刷新
                org.slf4j.LoggerFactory.getLogger(OrderServiceImpl.class)
                        .warn("订单导入后刷新周环比结果表失败：{}", ex.getMessage(), ex);
            }
            return result;
        } catch (IOException ex) {
            throw BizException.serverError("读取上传文件失败：" + ex.getMessage());
        }
    }

    /** 账号末位字母 → 中文国家名，映射来自基本信息表的 country / country_name 列。 */
    private Map<String, String> countryByLetterLookup() {
        Map<String, String> lookup = new LinkedHashMap<>();
        for (Map<String, Object> record : mapper.selectCountryLetters()) {
            String letter = RowValues.text(record.get("country")).trim().toUpperCase(Locale.ROOT);
            String country = RowValues.text(record.get("country_name"));
            if (letter.length() == 1 && !country.isEmpty()) {
                lookup.putIfAbsent(letter, country);
            }
        }
        return lookup;
    }

    /**
     * 串行导入：以命名锁保证同一时刻只有一个导入在写；仅替换文件覆盖到的（账号 + 下单日）范围。
     *
     * <p>记录已是逐条粒度，直接批量插入；表上不再有唯一键约束，
     * 幂等性完全依赖「先按范围删除再插入」。</p>
     */
    private Map<String, Object> replaceOrders(List<Map<String, Object>> records, int skippedCountryRows) {
        String lockName = properties.orderImportLock();
        Integer acquired = mapper.acquireLock(lockName, 10);
        if (acquired == null || acquired != 1) {
            throw BizException.conflict("另一个订单导入正在进行，请稍后重试");
        }
        try {
            // 只导入能在基本信息表按 ASIN + 国家匹配到的记录，匹配不到的直接跳过
            Set<String> known = new LinkedHashSet<>(mapper.selectKnownAsinCountries());
            List<Map<String, Object>> matched = new ArrayList<>();
            int unmatched = 0;
            for (Map<String, Object> record : records) {
                if (known.contains(RowValues.text(record.get("asin_country")))) {
                    matched.add(record);
                } else {
                    unmatched++;
                }
            }
            if (matched.isEmpty()) {
                throw BizException.badRequest("文件中的订单均无法匹配基本信息表，未导入任何数据");
            }
            Set<String> scopes = new TreeSet<>();
            for (Map<String, Object> record : matched) {
                scopes.add(RowValues.text(record.get("account")) + "|" + record.get("order_day"));
            }
            int replaced = 0;
            for (String scope : scopes) {
                String[] parts = scope.split("\\|", 2);
                replaced += mapper.deleteScope(parts[0], LocalDate.parse(parts[1]));
            }
            DynamicSql.insertRows(jdbcTemplate, "amz_order_asin_day", matched);

            List<LocalDate> days = matched.stream()
                    .map(record -> (LocalDate) record.get("order_day"))
                    .toList();
            LocalDate minDay = days.stream().min(LocalDate::compareTo).orElseThrow();
            LocalDate maxDay = days.stream().max(LocalDate::compareTo).orElseThrow();

            Map<String, Object> stats = new LinkedHashMap<>();
            stats.put("input_rows", records.size() + skippedCountryRows);
            stats.put("inserted_rows", matched.size());
            stats.put("replaced_rows", replaced);
            stats.put("skipped_rows", skippedCountryRows + unmatched);
            stats.put("skipped_country_rows", skippedCountryRows);
            stats.put("unmatched_rows", unmatched);
            stats.put("scope_count", scopes.size());
            stats.put("date_start", minDay.toString());
            stats.put("date_end", maxDay.toString());
            return stats;
        } finally {
            mapper.releaseLock(lockName);
        }
    }

    private List<String> orderDates(LocalDate latest) {
        if (latest == null) {
            return List.of();
        }
        List<String> dates = new ArrayList<>();
        for (int offset = 0; offset < WINDOW_DAYS; offset++) {
            dates.add(latest.minusDays(offset).toString());
        }
        return dates;
    }

    private String dateText(Object value) {
        if (value instanceof java.sql.Date date) {
            return date.toLocalDate().toString();
        }
        if (value instanceof LocalDate date) {
            return date.toString();
        }
        return RowValues.text(value);
    }

    private String trim(String value) {
        return value == null ? "" : value.trim();
    }
}