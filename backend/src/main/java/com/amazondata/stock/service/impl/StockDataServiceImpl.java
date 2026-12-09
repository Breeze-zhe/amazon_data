package com.amazondata.stock.service.impl;

import com.amazondata.auth.CurrentUser;
import com.amazondata.common.BizException;
import com.amazondata.common.RowValues;
import com.amazondata.stock.dto.StockImportResult;
import com.amazondata.stock.dto.StockPage;
import com.amazondata.stock.importer.StockExcelImporter;
import com.amazondata.stock.mapper.StockDataMapper;
import com.amazondata.stock.service.StockDataService;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class StockDataServiceImpl implements StockDataService {

    private static final Set<String> METRICS = Set.of(
            "pending_order", "adjustment_amount", "overdue_reassignment", "stocking_method");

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
    public StockImportResult importExcel(MultipartFile file) {
        return importer.importFile(file);
    }
}