package com.amazondata.inventory.service.impl;

import com.amazondata.auth.CurrentUser;
import com.amazondata.common.BizException;
import com.amazondata.common.CsvSupport;
import com.amazondata.common.DynamicSql;
import com.amazondata.common.ExcelSupport;
import com.amazondata.common.RowValues;
import com.amazondata.inventory.dto.InventoryImportResult;
import com.amazondata.inventory.dto.InventoryPage;
import com.amazondata.inventory.mapper.InventoryDataMapper;
import com.amazondata.inventory.service.InventoryDataService;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 库存列表（amz_inventory_data）：列表查询与「重点listing报告-导出销售作业Listing列表」多文件导入。
 *
 * <p>导入规则：
 * <ol>
 *   <li>支持一次上传多个 CSV / Excel 文件（同一天多次导入可分批上传）；</li>
 *   <li>按表头名映射字段（兼容全角/半角括号、空格），只取需求列；</li>
 *   <li>按「Seller SKU + 站点简称」拼接后与基本信息表 amazon_data.seller_sku_site
 *       匹配（忽略大小写），匹配不上的行不入库；</li>
 *   <li>导入日期取导入当天日期；同一天重复导入时先删除当天已有数据再写入（当天覆盖），
 *       历史日期的数据保留；同批次内相同 seller_sku_site 后出现的覆盖先出现的；</li>
 *   <li>列表默认展示最近一次导入日期的数据。</li>
 * </ol>
 * 数值列中的「-」、空串等无法解析的值统一按 NULL 处理。</p>
 */
@Service
public class InventoryDataServiceImpl implements InventoryDataService {

    private static final String TABLE = "amz_inventory_data";

    private enum Kind { TEXT, INT, DECIMAL }

    private record Column(String header, String column, Kind kind, int maxLength) {
    }

    private static final List<Column> COLUMNS = List.of(
            new Column("站点简称", "site_code", Kind.TEXT, 32),
            new Column("站点", "site", Kind.TEXT, 32),
            new Column("小组", "group_name", Kind.TEXT, 64),
            new Column("Seller SKU", "seller_sku", Kind.TEXT, 150),
            new Column("SKU", "sku", Kind.TEXT, 150),
            new Column("ASIN", "asin", Kind.TEXT, 32),
            new Column("渠道", "channel", Kind.TEXT, 32),
            new Column("Listing状态", "listing_status", Kind.TEXT, 64),
            new Column("近3天销量", "sales_3d", Kind.INT, 0),
            new Column("近7天销量", "sales_7d", Kind.INT, 0),
            new Column("近15天销量", "sales_15d", Kind.INT, 0),
            new Column("近30天销量", "sales_30d", Kind.INT, 0),
            new Column("近60天销量", "sales_60d", Kind.INT, 0),
            new Column("近90天销量", "sales_90d", Kind.INT, 0),
            new Column("近3天销售额", "sales_amount_3d", Kind.DECIMAL, 0),
            new Column("近7天销售额", "sales_amount_7d", Kind.DECIMAL, 0),
            new Column("近15天销售额", "sales_amount_15d", Kind.DECIMAL, 0),
            new Column("近30天销售额", "sales_amount_30d", Kind.DECIMAL, 0),
            new Column("近60天销售额", "sales_amount_60d", Kind.DECIMAL, 0),
            new Column("近90天销售额", "sales_amount_90d", Kind.DECIMAL, 0),
            new Column("买家访问次数", "buyer_visits", Kind.INT, 0),
            new Column("销售状态", "sales_status", Kind.TEXT, 64),
            new Column("库龄在90天内", "age_0_90", Kind.INT, 0),
            new Column("库龄在91到180天之间", "age_91_180", Kind.INT, 0),
            new Column("库龄在181到270天之间", "age_181_270", Kind.INT, 0),
            new Column("库龄在271到365天之间", "age_271_365", Kind.INT, 0),
            new Column("库龄在365天以上（非美英欧使用）", "age_365_plus_non_us_eu", Kind.INT, 0),
            new Column("库龄在366到455天之间（美英欧使用）", "age_366_455_us_eu", Kind.INT, 0),
            new Column("库龄在456天以上（美英欧使用）", "age_456_plus_us_eu", Kind.INT, 0),
            new Column("总库存", "total_inventory", Kind.INT, 0),
            new Column("在库", "in_stock", Kind.INT, 0),
            new Column("可配送", "available", Kind.INT, 0),
            new Column("不可售", "unsellable", Kind.INT, 0),
            new Column("预留", "reserved", Kind.INT, 0),
            new Column("在途", "in_transit", Kind.INT, 0),
            new Column("建单库存", "pending_order", Kind.INT, 0),
            new Column("采购成本", "purchase_cost", Kind.DECIMAL, 0)
    );

    /** 过滤关联必需的两列表头。 */
    private static final String HEADER_SELLER_SKU = "Seller SKU";
    private static final String HEADER_SITE_CODE = "站点简称";

    private final InventoryDataMapper mapper;
    private final JdbcTemplate jdbcTemplate;
    private final com.amazondata.inventory.service.InventoryKpiService kpiService;

    public InventoryDataServiceImpl(InventoryDataMapper mapper, JdbcTemplate jdbcTemplate,
                                    com.amazondata.inventory.service.InventoryKpiService kpiService) {
        this.mapper = mapper;
        this.jdbcTemplate = jdbcTemplate;
        this.kpiService = kpiService;
    }

    @Override
    public InventoryPage page(int page, int pageSize, String search, String importDate, String siteCode) {
        int current = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), 200);
        String keyword = search == null ? "" : search.trim();
        String code = siteCode == null ? "" : siteCode.trim();
        String scope = CurrentUser.operationScope();

        // 未指定导入日期时默认展示最近一次导入日期的数据
        String dateValue = importDate == null ? "" : importDate.trim();
        if (dateValue.isEmpty()) {
            String latest = mapper.selectLatestImportDate();
            dateValue = latest == null ? "" : latest;
        }
        List<String> dates = mapper.selectImportDates();

        if (dateValue.isEmpty()) {
            Map<String, List<String>> emptyFilters = new LinkedHashMap<>();
            emptyFilters.put("dates", dates);
            emptyFilters.put("siteCodes", List.of());
            return new InventoryPage(List.of(), Map.of(), emptyFilters, 0, current, size, 1);
        }

        long total = mapper.count(keyword, dateValue, code, scope);
        List<Map<String, Object>> rows = total == 0
                ? List.of()
                : mapper.selectPage(keyword, dateValue, code, scope, size, (current - 1) * size).stream()
                        .map(RowValues::serializeRow)
                        .toList();

        Map<String, Object> summary = mapper.selectSummary(keyword, dateValue, code, scope);
        Map<String, List<String>> filters = new LinkedHashMap<>();
        filters.put("dates", dates);
        filters.put("siteCodes", mapper.selectSiteCodes(dateValue, scope));

        return new InventoryPage(rows, summary == null ? Map.of() : summary, filters,
                total, current, size, Math.max((total + size - 1) / size, 1));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public InventoryImportResult importFiles(MultipartFile[] files) {
        if (files == null || files.length == 0) {
            throw BizException.badRequest("请选择要导入的文件");
        }
        List<MultipartFile> validFiles = new ArrayList<>();
        for (MultipartFile file : files) {
            if (file != null && !file.isEmpty()) {
                validFiles.add(file);
            }
        }
        if (validFiles.isEmpty()) {
            throw BizException.badRequest("请选择要导入的文件");
        }

        // 基本信息表 seller_sku_site（小写）集合，用于过滤
        Set<String> validKeys = new HashSet<>();
        for (String value : mapper.selectSellerSkuSites()) {
            if (value != null && !value.trim().isEmpty()) {
                validKeys.add(value.trim().toLowerCase(Locale.ROOT));
            }
        }

        LocalDate today = LocalDate.now();
        java.sql.Date importDate = java.sql.Date.valueOf(today);
        String importDateText = today.toString();

        Map<String, Map<String, Object>> merged = new LinkedHashMap<>();
        Set<String> missingHeaders = new HashSet<>();
        int fileCount = 0;
        int totalRows = 0;
        int skippedUnmatched = 0;
        int skippedMissingSku = 0;
        int skippedDuplicate = 0;

        for (MultipartFile file : validFiles) {
            fileCount++;
            String fileName = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
            List<String> headers;
            List<List<String>> dataRows;
            try {
                byte[] bytes = file.getBytes();
                if (fileName.toLowerCase(Locale.ROOT).endsWith(".csv")) {
                    CsvSupport.CsvTable table = CsvSupport.read(bytes);
                    headers = table.headers();
                    dataRows = table.rows();
                } else {
                    try (Workbook workbook = ExcelSupport.open(new ByteArrayInputStream(bytes))) {
                        Sheet sheet = workbook.getSheetAt(0);
                        headers = ExcelSupport.readHeaders(sheet);
                        dataRows = readExcelRows(sheet);
                    }
                }
            } catch (IOException ex) {
                throw BizException.serverError("读取上传文件失败（" + fileName + "）：" + ex.getMessage());
            } catch (RuntimeException ex) {
                throw BizException.badRequest("解析文件失败（" + fileName + "）：" + ex.getMessage());
            }

            Map<String, Integer> headerIndex = new LinkedHashMap<>();
            for (int index = 0; index < headers.size(); index++) {
                String key = ExcelSupport.normalizeHeader(headers.get(index));
                if (!key.isEmpty() && !headerIndex.containsKey(key)) {
                    headerIndex.put(key, index);
                }
            }
            Integer sellerSkuIndex = headerIndex.get(ExcelSupport.normalizeHeader(HEADER_SELLER_SKU));
            Integer siteCodeIndex = headerIndex.get(ExcelSupport.normalizeHeader(HEADER_SITE_CODE));
            if (sellerSkuIndex == null || siteCodeIndex == null) {
                throw BizException.badRequest("导入文件缺少必需列：「Seller SKU」「站点简称」（" + fileName + "）");
            }

            Map<Column, Integer> columnIndex = new LinkedHashMap<>();
            for (Column column : COLUMNS) {
                Integer index = headerIndex.get(ExcelSupport.normalizeHeader(column.header()));
                if (index == null) {
                    missingHeaders.add(column.header());
                } else {
                    columnIndex.put(column, index);
                }
            }

            for (List<String> raw : dataRows) {
                if (isBlankRow(raw)) {
                    continue;
                }
                totalRows++;
                String sellerSku = textAt(raw, sellerSkuIndex);
                String siteCode = textAt(raw, siteCodeIndex);
                if (sellerSku.isEmpty() || siteCode.isEmpty()) {
                    skippedMissingSku++;
                    continue;
                }
                String keyText = sellerSku + siteCode;
                String key = keyText.toLowerCase(Locale.ROOT);
                if (!validKeys.contains(key)) {
                    skippedUnmatched++;
                    continue;
                }

                Map<String, Object> dbRow = new LinkedHashMap<>();
                for (Map.Entry<Column, Integer> entry : columnIndex.entrySet()) {
                    Column column = entry.getKey();
                    String text = textAt(raw, entry.getValue());
                    Object value = switch (column.kind()) {
                        case TEXT -> text.isEmpty() || "-".equals(text) ? null : truncate(text, column.maxLength());
                        case INT -> parseInteger(text);
                        case DECIMAL -> parseDecimal(text);
                    };
                    if (value != null) {
                        dbRow.put(column.column(), value);
                    }
                }
                // 辅助列：Seller SKU + 站点简称，同时用于关联基本信息表 seller_sku_site
                dbRow.put("seller_sku_site", truncate(keyText, 200));
                dbRow.put("seller_sku", truncate(sellerSku, 150));
                dbRow.put("site_code", truncate(siteCode, 32));
                dbRow.put("import_date", importDate);

                if (merged.containsKey(key)) {
                    skippedDuplicate++;
                }
                merged.put(key, dbRow);
            }
        }

        List<Map<String, Object>> rows = new ArrayList<>(merged.values());
        // 同一天重复导入覆盖：先删除当天已有数据，再写入本次
        int deleted = mapper.deleteByImportDate(importDate);
        int inserted = rows.isEmpty() ? 0 : DynamicSql.insertRows(jdbcTemplate, TABLE, rows);

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("file_count", fileCount);
        stats.put("total_rows", totalRows);
        stats.put("inserted_rows", inserted);
        stats.put("deleted_rows", deleted);
        stats.put("skipped_unmatched_rows", skippedUnmatched);
        stats.put("skipped_missing_sku", skippedMissingSku);
        stats.put("skipped_duplicate_rows", skippedDuplicate);
        stats.put("import_date", importDateText);

        String message = String.format(
                "库存数据导入完成：读取 %d 个文件共 %d 行，匹配基本信息表入库 %d 条，未匹配过滤 %d 行，缺少关键字段 %d 行，导入日期 %s",
                fileCount, totalRows, inserted, skippedUnmatched, skippedMissingSku, importDateText);
        // 库存更新后清空基础概览 KPI 缓存，下次查询重新计算并缓存
        kpiService.clearCache();
        return new InventoryImportResult(stats, new ArrayList<>(missingHeaders), message);
    }

    /** Excel 行转为与 CSV 一致的文本矩阵（日期/数字按 ExcelSupport 规则转文本）。 */
    private List<List<String>> readExcelRows(Sheet sheet) {
        List<List<String>> rows = new ArrayList<>();
        for (int rowIndex = sheet.getFirstRowNum() + 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
            Row row = sheet.getRow(rowIndex);
            if (ExcelSupport.isEmptyRow(row)) {
                continue;
            }
            int lastCell = Math.max(row.getLastCellNum(), 0);
            List<String> values = new ArrayList<>(lastCell);
            for (int cellIndex = 0; cellIndex < lastCell; cellIndex++) {
                Cell cell = row.getCell(cellIndex);
                String text = ExcelSupport.cellText(cell);
                values.add(text == null ? "" : text);
            }
            rows.add(values);
        }
        return rows;
    }

    private boolean isBlankRow(List<String> values) {
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private String textAt(List<String> values, int index) {
        if (index < 0 || index >= values.size()) {
            return "";
        }
        String value = values.get(index);
        if (value == null) {
            return "";
        }
        return value.trim().replace("\t", "").trim();
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    /** 整数列：支持千分位，空串 /「-」/ 非数字返回 null。 */
    private Integer parseInteger(String text) {
        if (text.isEmpty() || "-".equals(text) || "--".equals(text)) {
            return null;
        }
        String cleaned = text.replace(",", "").replace("，", "").trim();
        if (cleaned.isEmpty() || "-".equals(cleaned)) {
            return null;
        }
        try {
            return (int) Math.round(Double.parseDouble(cleaned));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /** 金额列：支持货币符号/千分位，空串 /「-」/ 非数字返回 null。 */
    private BigDecimal parseDecimal(String text) {
        if (text.isEmpty() || "-".equals(text) || "--".equals(text)) {
            return null;
        }
        String cleaned = text.replaceAll("[¥￥$,，\\s元%]", "").trim();
        if (cleaned.isEmpty() || "-".equals(cleaned)) {
            return null;
        }
        try {
            return new BigDecimal(cleaned).setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
