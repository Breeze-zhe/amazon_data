package com.amazondata.stock.service.impl;

import com.amazondata.auth.CurrentUser;
import com.amazondata.common.BizException;
import com.amazondata.common.RowValues;
import com.amazondata.stock.dto.StockImportResult;
import com.amazondata.stock.dto.StockMatrix;
import com.amazondata.stock.dto.StockPage;
import com.amazondata.stock.importer.StockExcelImporter;
import com.amazondata.stock.mapper.StockDataMapper;
import com.amazondata.stock.service.StockDataService;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class StockDataServiceImpl implements StockDataService {

    private static final Set<String> METRICS = Set.of(
            "pending_order", "adjustment_amount", "overdue_reassignment", "stocking_method");

    /** 看板支持的指标筛选（camelCase）。 */
    private static final Set<String> METRIC_KEYS = Set.of(
            "pendingOrder", "inTransit", "adjustmentAmount", "overdueReassignment", "stockQuantity");

    /** 每周单元格里的指标字段。 */
    private static final List<String> CELL_FIELDS = List.of(
            "pendingOrder", "availableInventory", "inTransit", "adjustmentAmount",
            "overdueReassignment", "stockQuantity", "otherQuantity", "seaQuantity",
            "stockingMethod", "supportDays", "sellableDays", "weightedSales",
            "predictedDailySales", "predictedSupportDays", "stockStatus", "statusDays");

    /** 每个 SKU 的固定属性（取最新一周的值）。 */
    private static final List<String> FIXED_FIELDS = List.of(
            "sellerSku", "asin", "fnsku", "productName", "site", "groupName",
            "accountName", "account", "salesperson", "erpSku", "productType",
            "siteCategory", "mark", "productAttr", "fbaSizeCatalog", "capacityLevel",
            "firstLegMethod", "grossWeight", "dimensions", "boxQuantity",
            "minOrderQuantity", "supplyStatus", "peakMonths", "stockStatus", "stockDate");

    private final StockDataMapper mapper;
    private final StockExcelImporter importer;

    public StockDataServiceImpl(StockDataMapper mapper, StockExcelImporter importer) {
        this.mapper = mapper;
        this.importer = importer;
    }

    @Override
    public StockPage page(int page, int pageSize, String search, String metric) {
        int current = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), 200);
        String keyword = search == null ? "" : search.trim();
        String normalizedMetric = METRICS.contains(metric) ? metric : "";
        String scope = CurrentUser.operationScope();

        long total = mapper.count(keyword, normalizedMetric, scope);
        List<Map<String, Object>> rows = total == 0
                ? List.of()
                : mapper.selectPage(keyword, normalizedMetric, scope, size, (current - 1) * size).stream()
                        .map(RowValues::serializeRow)
                        .toList();

        String latestDate = RowValues.text(mapper.selectLatestDate());
        return new StockPage(rows, summary(scope), normalizedMetric, total, current, size,
                Math.max((total + size - 1) / size, 1), latestDate);
    }

    private Map<String, Long> summary(String scope) {
        Map<String, Object> record = mapper.selectSummary(scope);
        Map<String, Long> summary = new LinkedHashMap<>();
        for (String key : List.of("pending_order", "adjustment_amount", "overdue_reassignment", "stocking_method")) {
            summary.put(key, (long) RowValues.intValue(record == null ? null : record.get(key), 0));
        }
        return summary;
    }

    @Override
    public Map<String, Object> history(String sellerSku) {
        String sku = sellerSku == null ? "" : sellerSku.trim();
        if (sku.isEmpty()) {
            throw BizException.badRequest("seller_sku is required");
        }
        List<Map<String, Object>> rows = mapper.selectHistory(sku, CurrentUser.operationScope()).stream()
                .map(RowValues::serializeRow)
                .toList();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("seller_sku", sku);
        payload.put("rows", rows);
        payload.put("total", rows.size());
        return payload;
    }

    @Override
    public StockMatrix matrix(int page, int pageSize, String search, String metric, int weekLimit) {
        int current = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), 200);
        int weeks = Math.min(Math.max(weekLimit, 1), 52);
        String keyword = search == null ? "" : search.trim();
        String normalizedMetric = METRIC_KEYS.contains(metric) ? metric : "";
        // 数据权限：运营只能看到 amazon_data.operation 等于自己的 SKU；admin/只读为 null（不限制）
        String scope = CurrentUser.operationScope();

        // 先按降序取「最近 N 周」，再反转为升序展示（最早周在最左，与图片一致）
        List<Map<String, Object>> weekRecords = mapper.selectWeekLabels(weeks, scope);
        List<String> weekLabels = new ArrayList<>();
        List<Map<String, Object>> weeksMeta = new ArrayList<>();
        for (Map<String, Object> record : weekRecords) {
            String label = RowValues.text(record.get("week_label"));
            if (label.isEmpty()) {
                continue;
            }
            weekLabels.add(label);
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("weekLabel", label);
            meta.put("stockDate", RowValues.text(record.get("stock_date")));
            weeksMeta.add(meta);
        }
        // 转为升序：最早周在最左
        java.util.Collections.reverse(weekLabels);
        java.util.Collections.reverse(weeksMeta);

        Map<String, Object> emptySummary = new LinkedHashMap<>();
        emptySummary.put("skuCount", 0L);
        emptySummary.put("pendingCount", 0L);
        emptySummary.put("inTransitCount", 0L);
        emptySummary.put("adjustmentCount", 0L);
        emptySummary.put("overdueCount", 0L);
        emptySummary.put("stockCount", 0L);

        if (weekLabels.isEmpty()) {
            return new StockMatrix(List.of(), List.of(), emptySummary, List.of(), 0, current, size, 1);
        }

        long total = mapper.countMatrixSkus(weekLabels, keyword, normalizedMetric, scope);
        if (total == 0) {
            return new StockMatrix(weekLabels, weeksMeta, emptySummary, List.of(), 0, current, size, 1);
        }

        List<String> skus = mapper.selectMatrixSkus(weekLabels, keyword, normalizedMetric, scope, size, (current - 1) * size);
        List<Map<String, Object>> flat = skus.isEmpty()
                ? List.of()
                : mapper.selectMatrixRows(weekLabels, skus, scope);
        List<Map<String, Object>> rows = assemble(flat, weekLabels);

        return new StockMatrix(weekLabels, weeksMeta,
                normalizeSummary(mapper.selectMatrixSummary(weekLabels, keyword, normalizedMetric, scope)),
                rows, total, current, size, Math.max((total + size - 1) / size, 1));
    }

    /**
     * 把扁平的 (SKU, 周) 记录组装成矩阵行。
     *
     * <p>固定属性取该 SKU 最新一周的值（避免历史周缺字段导致空白），
     * weekly 是「周标签 → 该周指标」的映射，前端按 weekLabels 顺序取格子。</p>
     */
    private List<Map<String, Object>> assemble(List<Map<String, Object>> flat, List<String> weekLabels) {
        // weekLabels 已升序，最后一个即最新周
        String latestWeek = weekLabels.isEmpty() ? "" : weekLabels.get(weekLabels.size() - 1);
        Map<String, Map<String, Object>> bySku = new LinkedHashMap<>();
        for (Map<String, Object> record : flat) {
            String sku = RowValues.text(record.get("sellerSku"));
            if (sku.isEmpty()) {
                continue;
            }
            Map<String, Object> row = bySku.computeIfAbsent(sku, key -> {
                Map<String, Object> created = new LinkedHashMap<>();
                created.put("sellerSku", key);
                created.put("weekly", new LinkedHashMap<String, Object>());
                return created;
            });

            String weekLabel = RowValues.text(record.get("weekLabel"));
            Map<String, Object> cell = new LinkedHashMap<>();
            for (String field : CELL_FIELDS) {
                cell.put(field, record.get(field));
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> weekly = (Map<String, Object>) row.get("weekly");
            weekly.put(weekLabel, cell);

            // 固定属性取最新周的值：其它周可能缺字段，用最新周最贴近当前状态
            if (!row.containsKey("_fixedFrom") || weekLabel.equals(latestWeek)) {
                copyFixedFields(record, row);
                row.put("_fixedFrom", weekLabel);
            }
        }
        for (Map<String, Object> row : bySku.values()) {
            row.remove("_fixedFrom");
        }
        return new ArrayList<>(bySku.values());
    }

    private void copyFixedFields(Map<String, Object> source, Map<String, Object> target) {
        for (String field : FIXED_FIELDS) {
            target.put(field, source.get(field));
        }
    }

    private Map<String, Object> normalizeSummary(Map<String, Object> record) {
        Map<String, Object> summary = new LinkedHashMap<>();
        for (String key : List.of("skuCount", "pendingCount", "inTransitCount",
                "adjustmentCount", "overdueCount", "stockCount")) {
            Object value = record == null ? null : record.get(key);
            summary.put(key, value == null ? 0L : ((Number) value).longValue());
        }
        return summary;
    }

    @Override
    public StockImportResult importExcel(MultipartFile file) {
        return importer.importFile(file);
    }
}