package com.amazondata.adpush.service.impl;

import com.amazondata.adpush.dto.AdGroupPage;
import com.amazondata.adpush.dto.AdMonitorDashboard;
import com.amazondata.adpush.dto.AdMonitorMeta;
import com.amazondata.adpush.dto.AdPushImportResult;
import com.amazondata.adpush.dto.AdPushPage;
import com.amazondata.adpush.mapper.AdProductPushMapper;
import com.amazondata.adpush.service.AdProductPushService;
import com.amazondata.auth.CurrentUser;
import com.amazondata.common.BizException;
import com.amazondata.common.DynamicSql;
import com.amazondata.common.ExcelSupport;
import com.amazondata.common.RowValues;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 广告监控：商品推广表文件夹导入与广告组维度列表。
 *
 * <p>导入规则：
 * <ol>
 *   <li>读取文件夹内全部 .xlsx / .xls（跳过 Excel 临时文件 ~$*.xlsx 与非表格文件）；</li>
 *   <li>数据日期取「文件名中的 yyyyMMdd」（0BC-20261027.xlsx → 2026-10-27），
 *       账号简称取文件名前缀（0BC）；</li>
 *   <li>按「数据日期 + 账号简称 + 广告组名称」分组：展示量 / 点击量 / 花费 /
 *       7天总销售额 / 7天总销售量 求和，单次点击成本 (CPC) 取组内有点击记录的平均值；</li>
 *   <li>货币 / 广告组合名称 / 广告活动名称 / 国家/地区 / 广告SKU / 广告ASIN 取组内出现次数最多的值；</li>
 *   <li>每个分组保存一条；同一「数据日期 + 账号」重复导入时先删后插（覆盖），历史日期保留。</li>
 * </ol>
 * </p>
 */
@Service
public class AdProductPushServiceImpl implements AdProductPushService {

    private static final String TABLE = "amz_ad_product_push";

    /** 表头（归一化后）常量：normalizeHeader 会去掉空格、括号、# 等符号。 */
    private static final String H_AD_GROUP = ExcelSupport.normalizeHeader("广告组名称");
    private static final String H_PORTFOLIO = ExcelSupport.normalizeHeader("广告组合名称");
    private static final String H_CURRENCY = ExcelSupport.normalizeHeader("货币");
    private static final String H_CAMPAIGN = ExcelSupport.normalizeHeader("广告活动名称");
    private static final String H_COUNTRY = ExcelSupport.normalizeHeader("国家/地区");
    private static final String H_AD_SKU = ExcelSupport.normalizeHeader("广告SKU");
    private static final String H_AD_ASIN = ExcelSupport.normalizeHeader("广告ASIN");
    private static final String H_IMPRESSIONS = ExcelSupport.normalizeHeader("展示量");
    private static final String H_CLICKS = ExcelSupport.normalizeHeader("点击量");
    private static final String H_CPC = ExcelSupport.normalizeHeader("单次点击成本 (CPC)");
    private static final String H_SPEND = ExcelSupport.normalizeHeader("花费");
    private static final String H_SALES_7D = ExcelSupport.normalizeHeader("7天总销售额");
    private static final String H_UNITS_7D = ExcelSupport.normalizeHeader("7天总销售量(#)");

    private static final Pattern FILE_DATE = Pattern.compile("(?<!\\d)(20\\d{2})(\\d{2})(\\d{2})(?!\\d)");

    private final AdProductPushMapper mapper;
    private final JdbcTemplate jdbcTemplate;

    public AdProductPushServiceImpl(AdProductPushMapper mapper, JdbcTemplate jdbcTemplate) {
        this.mapper = mapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public AdPushPage page(int page, int pageSize, String search, String statDate, String country) {
        int current = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), 200);
        String keyword = search == null ? "" : search.trim();
        String dateValue = statDate == null ? "" : statDate.trim();
        String countryValue = country == null ? "" : country.trim();

        long total = mapper.count(keyword, dateValue, countryValue);
        List<Map<String, Object>> rows = total == 0
                ? List.of()
                : mapper.selectPage(keyword, dateValue, countryValue, size, (current - 1) * size).stream()
                        .map(RowValues::serializeRow)
                        .toList();

        Map<String, Object> summary = mapper.selectSummary(keyword, dateValue, countryValue);
        Map<String, List<String>> filters = new LinkedHashMap<>();
        filters.put("dates", mapper.selectDates());
        filters.put("countries", mapper.selectCountries());

        return new AdPushPage(rows, summary == null ? Map.of() : summary, filters,
                total, current, size, Math.max((total + size - 1) / size, 1));
    }

    @Override
    public AdMonitorMeta meta(String currency) {
        String scope = CurrentUser.operationScope();
        Map<String, Object> range = mapper.selectMetaRange(scope);
        String minPeriod = range == null ? "" : RowValues.text(range.get("minPeriod"));
        String maxPeriod = range == null ? "" : RowValues.text(range.get("maxPeriod"));
        List<String> currencies = mapper.selectMetaCurrencies(scope);
        // 默认优先澳元（与页面示例一致），无数据时返回空串
        String defaultCurrency = currencies.contains("AUD")
                ? "AUD"
                : (currencies.isEmpty() ? "" : currencies.get(0));
        // 广告组合随币种联动，currency 为空表示全部币种
        List<String> portfolios = mapper.selectMetaPortfolios(trim(currency), scope);
        return new AdMonitorMeta(minPeriod, maxPeriod, currencies, portfolios, defaultCurrency);
    }

    @Override
    public AdMonitorDashboard dashboard(String mode, String start, String end, String currency,
                                        String portfolio, String search, int page, int pageSize) {
        int current = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), 200);
        String modeValue = "month".equalsIgnoreCase(trim(mode)) ? "month" : "week";
        String startValue = trim(start);
        String endValue = trim(end);
        String currencyValue = trim(currency);
        String portfolioValue = trim(portfolio);
        String keyword = trim(search);
        // 数据权限：运营角色按基本信息表 amazon_data.operation 过滤，管理员/只读不限制
        String scope = CurrentUser.operationScope();

        long total = mapper.countProducts(startValue, endValue, currencyValue, portfolioValue, keyword, scope);
        List<Map<String, Object>> rows = total == 0
                ? List.of()
                : mapper.selectProductRows(startValue, endValue, currencyValue, portfolioValue, keyword, scope,
                                size, (current - 1) * size).stream()
                        .map(RowValues::serializeRow)
                        .toList();
        Map<String, Object> summary = mapper.selectDashboardSummary(
                startValue, endValue, currencyValue, portfolioValue, keyword, scope);
        List<Map<String, Object>> trend = mapper.selectTrend(
                        modeValue, startValue, endValue, currencyValue, portfolioValue, keyword, scope).stream()
                .map(RowValues::serializeRow)
                .toList();

        return new AdMonitorDashboard(summary == null ? Map.of() : summary, trend, rows,
                total, current, size, Math.max((total + size - 1) / size, 1));
    }

    @Override
    public AdGroupPage adGroups(String asin, String country, String site, String start, String end,
                                String currency, String portfolio, int page, int pageSize) {
        int current = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), 200);
        String asinValue = trim(asin);
        String countryValue = trim(country);
        String siteValue = trim(site);
        String startValue = trim(start);
        String endValue = trim(end);
        String currencyValue = trim(currency);
        String portfolioValue = trim(portfolio);
        String scope = CurrentUser.operationScope();

        long total = mapper.countAdGroups(asinValue, countryValue, siteValue, startValue, endValue,
                currencyValue, portfolioValue, scope);
        List<Map<String, Object>> rows = total == 0
                ? List.of()
                : mapper.selectAdGroups(asinValue, countryValue, siteValue, startValue, endValue,
                                currencyValue, portfolioValue, scope, size, (current - 1) * size).stream()
                        .map(RowValues::serializeRow)
                        .toList();
        return new AdGroupPage(rows, total, current, size, Math.max((total + size - 1) / size, 1));
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdPushImportResult importFolder(List<MultipartFile> files) {
        if (files == null || files.isEmpty()) {
            throw BizException.badRequest("请选择包含商品推广表的文件夹");
        }

        Map<String, GroupAgg> groups = new LinkedHashMap<>();
        Set<String> scopes = new LinkedHashSet<>();
        List<String> errors = new ArrayList<>();
        int totalFiles = 0;
        int parsedFiles = 0;
        int skippedFiles = 0;
        int rowsRead = 0;

        for (MultipartFile file : files) {
            if (file == null || file.isEmpty()) {
                continue;
            }
            String fileName = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
            // 前端上传文件夹时可能带相对路径，这里只取文件名部分
            fileName = fileName.replace('\\', '/');
            int slash = fileName.lastIndexOf('/');
            if (slash >= 0) {
                fileName = fileName.substring(slash + 1);
            }
            String lower = fileName.toLowerCase(Locale.ROOT);
            if (!lower.endsWith(".xlsx") && !lower.endsWith(".xls")) {
                continue;
            }
            if (fileName.startsWith("~$")) {
                continue;
            }
            totalFiles++;

            LocalDate statDate = parseFileDate(fileName);
            if (statDate == null) {
                skippedFiles++;
                errors.add(fileName + "：文件名未包含 yyyyMMdd 日期，已跳过");
                continue;
            }
            String account = parseAccount(fileName);
            try {
                int rows = parseWorkbook(file, fileName, statDate, account, groups, errors);
                rowsRead += rows;
                parsedFiles++;
                scopes.add(scopeKey(statDate, account));
            } catch (IOException ex) {
                skippedFiles++;
                errors.add(fileName + "：读取失败（" + ex.getMessage() + "），已跳过");
            } catch (RuntimeException ex) {
                skippedFiles++;
                errors.add(fileName + "：" + ex.getMessage() + "，已跳过");
            }
        }

        if (groups.isEmpty()) {
            Map<String, Object> stats = stats(totalFiles, parsedFiles, skippedFiles, rowsRead, 0, 0);
            return new AdPushImportResult(stats, errors,
                    errors.isEmpty()
                            ? "未读取到可导入的推广表数据，请确认文件夹内包含 .xlsx / .xls 推广表"
                            : "未导入任何数据：" + errors.get(0));
        }

        // 按「日期 + 账号」覆盖：先删除本次覆盖到的范围，再写入聚合结果
        int deleted = 0;
        for (String scope : scopes) {
            String[] parts = scope.split("\\|", 2);
            deleted += mapper.deleteByDateAccount(LocalDate.parse(parts[0]), parts[1]);
        }

        List<Map<String, Object>> rows = new ArrayList<>(groups.size());
        for (GroupAgg agg : groups.values()) {
            rows.add(agg.toRow());
        }
        int inserted = DynamicSql.insertRows(jdbcTemplate, TABLE, rows);

        Map<String, Object> stats = stats(totalFiles, parsedFiles, skippedFiles, rowsRead, deleted, inserted);
        String message = String.format(
                "广告推广导入完成：读取 %d 个文件（有效 %d 行），按「日期 + 账号 + 广告组名称」聚合保存 %d 条，跳过 %d 个文件",
                totalFiles, rowsRead, inserted, skippedFiles);
        return new AdPushImportResult(stats, errors, message);
    }

    private Map<String, Object> stats(int totalFiles, int parsedFiles, int skippedFiles,
                                      int rowsRead, int deletedRows, int savedRows) {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("total_files", totalFiles);
        stats.put("parsed_files", parsedFiles);
        stats.put("skipped_files", skippedFiles);
        stats.put("rows_read", rowsRead);
        stats.put("deleted_rows", deletedRows);
        stats.put("saved_rows", savedRows);
        return stats;
    }

    /** 解析单个工作簿，把行聚合进 groups；返回读取的有效行数。 */
    private int parseWorkbook(MultipartFile file, String fileName, LocalDate statDate, String account,
                              Map<String, GroupAgg> groups, List<String> errors) throws IOException {
        try (Workbook workbook = ExcelSupport.open(file.getInputStream())) {
            if (workbook.getNumberOfSheets() == 0) {
                throw new IllegalStateException("工作表为空");
            }
            Sheet sheet = workbook.getSheetAt(0);
            List<String> headers = ExcelSupport.readHeaders(sheet);
            Map<String, Integer> index = new LinkedHashMap<>();
            for (int i = 0; i < headers.size(); i++) {
                String key = ExcelSupport.normalizeHeader(headers.get(i));
                if (!key.isEmpty() && !index.containsKey(key)) {
                    index.put(key, i);
                }
            }
            Integer groupIndex = index.get(H_AD_GROUP);
            if (groupIndex == null) {
                throw new IllegalStateException("缺少必需列「广告组名称」");
            }
            List<String> missing = new ArrayList<>();
            for (String[] header : new String[][]{
                    {"广告组合名称", H_PORTFOLIO}, {"广告活动名称", H_CAMPAIGN}, {"货币", H_CURRENCY}, {"国家/地区", H_COUNTRY},
                    {"广告SKU", H_AD_SKU}, {"广告ASIN", H_AD_ASIN}, {"展示量", H_IMPRESSIONS},
                    {"点击量", H_CLICKS}, {"单次点击成本 (CPC)", H_CPC}, {"花费", H_SPEND},
                    {"7天总销售额", H_SALES_7D}, {"7天总销售量(#)", H_UNITS_7D}}) {
                if (!index.containsKey(header[1])) {
                    missing.add(header[0]);
                }
            }
            if (!missing.isEmpty()) {
                errors.add(fileName + "：缺少列 " + String.join("、", missing) + "，缺失列按 0 / 空处理");
            }

            int rowsRead = 0;
            for (int rowIndex = sheet.getFirstRowNum() + 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
                Row row = sheet.getRow(rowIndex);
                if (ExcelSupport.isEmptyRow(row)) {
                    continue;
                }
                String adGroup = truncate(cellText(row, groupIndex), 255);
                if (adGroup.isEmpty()) {
                    continue;
                }
                rowsRead++;
                String scope = scopeKey(statDate, account);
                String key = scope + "|" + adGroup;
                GroupAgg agg = groups.computeIfAbsent(key,
                        ignored -> new GroupAgg(statDate, account, adGroup, fileName));

                agg.addMode("currency", truncate(cellText(row, index.get(H_CURRENCY)), 16));
                agg.addMode("portfolioName", truncate(cellText(row, index.get(H_PORTFOLIO)), 255));
                agg.addMode("campaignName", truncate(cellText(row, index.get(H_CAMPAIGN)), 255));
                agg.addMode("country", truncate(cellText(row, index.get(H_COUNTRY)), 64));
                agg.addMode("adSku", truncate(cellText(row, index.get(H_AD_SKU)), 500));
                agg.addMode("adAsin", truncate(cellText(row, index.get(H_AD_ASIN)), 32));

                BigDecimal impressions = decimalAt(row, index.get(H_IMPRESSIONS));
                BigDecimal clicks = decimalAt(row, index.get(H_CLICKS));
                BigDecimal cpc = decimalAt(row, index.get(H_CPC));
                BigDecimal spend = decimalAt(row, index.get(H_SPEND));
                BigDecimal sales = decimalAt(row, index.get(H_SALES_7D));
                BigDecimal units = decimalAt(row, index.get(H_UNITS_7D));

                agg.impressions += impressions == null ? 0L : impressions.longValue();
                agg.clicks += clicks == null ? 0L : clicks.longValue();
                agg.spend = agg.spend.add(spend == null ? BigDecimal.ZERO : spend);
                agg.sales7d = agg.sales7d.add(sales == null ? BigDecimal.ZERO : sales);
                agg.units7d += units == null ? 0 : units.setScale(0, RoundingMode.HALF_UP).intValue();
                // CPC 平均值只统计有点击的有效记录（无点击的行 CPC 为 0，不参与平均）
                if (clicks != null && clicks.signum() > 0 && cpc != null && cpc.signum() > 0) {
                    agg.cpcSum = agg.cpcSum.add(cpc);
                    agg.cpcCount++;
                }
            }
            return rowsRead;
        }
    }

    /** 文件名中的日期：取最后一个 yyyyMMdd（00BC-20261027.xlsx → 2026-10-27）。 */
    private LocalDate parseFileDate(String fileName) {
        Matcher matcher = FILE_DATE.matcher(fileName);
        LocalDate result = null;
        while (matcher.find()) {
            try {
                LocalDate candidate = LocalDate.of(
                        Integer.parseInt(matcher.group(1)),
                        Integer.parseInt(matcher.group(2)),
                        Integer.parseInt(matcher.group(3)));
                result = candidate;
            } catch (RuntimeException ignored) {
                // 非法日期忽略，继续尝试后面的匹配
            }
        }
        return result;
    }

    /** 账号简称：取文件名第一个「-」或「_」之前的部分（0BC-20261027.xlsx → 0BC）。 */
    private String parseAccount(String fileName) {
        String base = fileName;
        int dot = base.lastIndexOf('.');
        if (dot > 0) {
            base = base.substring(0, dot);
        }
        int cut = base.length();
        int dash = base.indexOf('-');
        int underscore = base.indexOf('_');
        if (dash > 0 && dash < cut) {
            cut = dash;
        }
        if (underscore > 0 && underscore < cut) {
            cut = underscore;
        }
        return truncate(base.substring(0, cut).trim(), 32);
    }

    private String scopeKey(LocalDate statDate, String account) {
        return statDate + "|" + account;
    }

    private String cellText(Row row, Integer index) {
        if (index == null || row == null) {
            return "";
        }
        String text = ExcelSupport.cellText(row.getCell(index));
        return text == null ? "" : text.replace("\t", "").trim();
    }

    private BigDecimal decimalAt(Row row, Integer index) {
        if (index == null || row == null) {
            return null;
        }
        Cell cell = row.getCell(index);
        BigDecimal value = ExcelSupport.cellDecimal(cell);
        if (value != null) {
            return value;
        }
        String text = cellText(row, index);
        if (text.isEmpty() || "null".equalsIgnoreCase(text) || "-".equals(text)) {
            return null;
        }
        return RowValues.decimal(text.replace(",", ""));
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    /** 单个分组的累加器。 */
    private static final class GroupAgg {
        private final LocalDate statDate;
        private final String account;
        private final String adGroup;
        private final String sourceFile;
        private final Map<String, Map<String, Integer>> modeCounts = new LinkedHashMap<>();
        private long impressions;
        private long clicks;
        private BigDecimal cpcSum = BigDecimal.ZERO;
        private int cpcCount;
        private BigDecimal spend = BigDecimal.ZERO;
        private BigDecimal sales7d = BigDecimal.ZERO;
        private int units7d;

        private GroupAgg(LocalDate statDate, String account, String adGroup, String sourceFile) {
            this.statDate = statDate;
            this.account = account;
            this.adGroup = adGroup;
            this.sourceFile = sourceFile;
        }

        /** 记录某个文本字段的取值出现次数，用于最后取众数。 */
        private void addMode(String field, String value) {
            if (value == null || value.isEmpty()) {
                return;
            }
            modeCounts.computeIfAbsent(field, ignored -> new LinkedHashMap<>())
                    .merge(value, 1, Integer::sum);
        }

        /** 取该字段出现次数最多的值；并列时取最先出现的值。 */
        private String mode(String field) {
            Map<String, Integer> counts = modeCounts.get(field);
            if (counts == null || counts.isEmpty()) {
                return null;
            }
            String best = null;
            int bestCount = -1;
            for (Map.Entry<String, Integer> entry : counts.entrySet()) {
                if (entry.getValue() > bestCount) {
                    best = entry.getKey();
                    bestCount = entry.getValue();
                }
            }
            return best;
        }

        private Map<String, Object> toRow() {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("stat_date", java.sql.Date.valueOf(statDate));
            row.put("account_short", account);
            row.put("portfolio_name", mode("portfolioName"));
            row.put("currency", mode("currency"));
            row.put("campaign_name", mode("campaignName"));
            row.put("ad_group_name", adGroup);
            row.put("country", mode("country"));
            row.put("ad_sku", mode("adSku"));
            row.put("ad_asin", mode("adAsin"));
            row.put("impressions", impressions);
            row.put("clicks", clicks);
            row.put("cpc", cpcCount == 0 ? null
                    : cpcSum.divide(BigDecimal.valueOf(cpcCount), 4, RoundingMode.HALF_UP));
            row.put("spend", spend.setScale(4, RoundingMode.HALF_UP));
            row.put("sales_7d", sales7d.setScale(4, RoundingMode.HALF_UP));
            row.put("units_7d", units7d);
            // 比率字段：均在分组求和后计算，存小数形式（0.0096 表示 0.96%），分母为 0 时留空
            row.put("acos", ratio(spend, sales7d));
            row.put("cvr", ratio(BigDecimal.valueOf(units7d), BigDecimal.valueOf(clicks)));
            row.put("ctr", ratio(BigDecimal.valueOf(clicks), BigDecimal.valueOf(impressions)));
            // TACOS 暂不计算，导入时留空，后续业务写入
            row.put("tacos", null);
            row.put("source_file", sourceFile);
            return row;
        }

        /** 比率计算：分子 / 分母，保留 6 位小数；分母为 0 或空时返回 null。 */
        private static BigDecimal ratio(BigDecimal numerator, BigDecimal denominator) {
            if (numerator == null || denominator == null || denominator.signum() <= 0) {
                return null;
            }
            return numerator.divide(denominator, 6, RoundingMode.HALF_UP);
        }
    }
}
