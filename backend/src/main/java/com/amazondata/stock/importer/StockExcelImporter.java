package com.amazondata.stock.importer;

import com.amazondata.common.BizException;
import com.amazondata.common.DynamicSql;
import com.amazondata.common.ExcelSupport;
import com.amazondata.common.RowValues;
import com.amazondata.stock.dto.StockImportResult;
import com.amazondata.stock.mapper.StockDataMapper;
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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 库存 Excel 导入：按 Seller SKU 关联 amazon_data，导入日期取当天。
 */
@Service
public class StockExcelImporter {

    private static final String TABLE = "stock_data";

    /** Excel 表头 → stock_data 列 */
    private static final Map<String, String> HEADER_TO_COLUMN = new LinkedHashMap<>();

    private static final Set<String> NUMERIC_COLUMNS = Set.of(
            "available_inventory", "in_transit", "pending_order", "adjustment_amount",
            "overdue_reassignment", "sea_quantity", "air_quantity");

    static {
        HEADER_TO_COLUMN.put("seller_sku", "seller_sku");
        HEADER_TO_COLUMN.put("FBA可用库存", "available_inventory");
        HEADER_TO_COLUMN.put("国际在途", "in_transit");
        HEADER_TO_COLUMN.put("厚街待建单数量", "pending_order");
        HEADER_TO_COLUMN.put("调整量d待备货数量", "adjustment_amount");
        HEADER_TO_COLUMN.put("货件超期关闭等待改派数量", "overdue_reassignment");
        HEADER_TO_COLUMN.put("销售建议头程方式", "stocking_method");
        HEADER_TO_COLUMN.put("销售建议空运数量", "sea_quantity");
        HEADER_TO_COLUMN.put("销售建议其他运输方式数量", "air_quantity");
    }

    private final StockDataMapper mapper;
    private final JdbcTemplate jdbcTemplate;

    public StockExcelImporter(StockDataMapper mapper, JdbcTemplate jdbcTemplate) {
        this.mapper = mapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(rollbackFor = Exception.class)
    public StockImportResult importFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw BizException.badRequest("请选择要导入的 Excel 文件");
        }
        try (Workbook workbook = ExcelSupport.open(file.getInputStream())) {
            return importWorkbook(workbook);
        } catch (IOException ex) {
            throw BizException.serverError("读取上传文件失败：" + ex.getMessage());
        }
    }

    private StockImportResult importWorkbook(Workbook workbook) {
        Sheet sheet = workbook.getSheetAt(0);
        List<String> headers = ExcelSupport.readHeaders(sheet);
        Map<String, String> headerIndex = ExcelSupport.headerIndex(headers);

        Map<String, Integer> excelMapping = new LinkedHashMap<>();
        List<String> missingHeaders = new ArrayList<>();
        for (Map.Entry<String, String> entry : HEADER_TO_COLUMN.entrySet()) {
            String actual = headerIndex.get(ExcelSupport.normalizeHeader(entry.getKey()));
            if (actual == null) {
                missingHeaders.add(entry.getKey());
            } else {
                excelMapping.put(entry.getValue(), headers.indexOf(actual));
            }
        }
        if (!excelMapping.containsKey("seller_sku")) {
            throw BizException.badRequest("导入文件缺少 seller_sku 表头");
        }

        List<String> stockColumns = insertableColumns();
        for (String required : List.of("data_id", "seller_sku", "stock_date")) {
            if (!stockColumns.contains(required)) {
                throw BizException.serverError("stock_data 表缺少字段: " + required);
            }
        }

        int skuColumn = excelMapping.get("seller_sku");
        List<String> skus = new ArrayList<>();
        Set<String> seenSkus = new LinkedHashSet<>();
        for (int rowIndex = sheet.getFirstRowNum() + 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
            Row row = sheet.getRow(rowIndex);
            if (ExcelSupport.isEmptyRow(row)) {
                continue;
            }
            String sku = RowValues.text(ExcelSupport.cellText(row.getCell(skuColumn)));
            if (!sku.isEmpty() && seenSkus.add(sku)) {
                skus.add(sku);
            }
        }

        Map<String, Long> skuToDataId = new LinkedHashMap<>();
        if (!skus.isEmpty()) {
            for (Map<String, Object> record : mapper.selectProductsBySkus(skus)) {
                String sku = RowValues.text(record.get("seller_sku"));
                if (!sku.isEmpty()) {
                    skuToDataId.putIfAbsent(sku, ((Number) record.get("id")).longValue());
                }
            }
        }

        LocalDate importDate = LocalDate.now();
        List<Map<String, Object>> rows = new ArrayList<>();
        int skippedMissingSku = 0;
        int skippedUnmatchedSku = 0;
        int skippedEmptyRows = 0;
        int totalRows = 0;

        for (int rowIndex = sheet.getFirstRowNum() + 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
            Row row = sheet.getRow(rowIndex);
            if (ExcelSupport.isEmptyRow(row)) {
                continue;
            }
            totalRows++;
            String sku = RowValues.text(ExcelSupport.cellText(row.getCell(skuColumn)));
            if (sku.isEmpty()) {
                skippedMissingSku++;
                continue;
            }
            Long dataId = skuToDataId.get(sku);
            if (dataId == null) {
                skippedUnmatchedSku++;
                continue;
            }
            Map<String, Object> dbRow = new LinkedHashMap<>();
            dbRow.put("data_id", String.valueOf(dataId));
            dbRow.put("seller_sku", sku);
            dbRow.put("stock_date", importDate);

            int dataFieldCount = 0;
            for (Map.Entry<String, Integer> entry : excelMapping.entrySet()) {
                String column = entry.getKey();
                if ("seller_sku".equals(column) || !stockColumns.contains(column)) {
                    continue;
                }
                Cell cell = row.getCell(entry.getValue());
                Object value = NUMERIC_COLUMNS.contains(column)
                        ? normalizeNumber(cell)
                        : normalizeText(cell);
                dbRow.put(column, value);
                if (value != null && !"".equals(value)) {
                    dataFieldCount++;
                }
            }
            if (dataFieldCount == 0) {
                skippedEmptyRows++;
                continue;
            }
            rows.add(dbRow);
        }

        int inserted = 0;
        if (!rows.isEmpty()) {
            inserted = DynamicSql.insertRows(jdbcTemplate, TABLE, rows);
        }

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("total_rows", totalRows);
        stats.put("inserted_rows", inserted);
        stats.put("skipped_missing_sku", skippedMissingSku);
        stats.put("skipped_unmatched_sku", skippedUnmatchedSku);
        stats.put("skipped_empty_rows", skippedEmptyRows);

        return new StockImportResult(stats, missingHeaders, importDate.toString(), "库存数据导入完成");
    }

    private List<String> insertableColumns() {
        List<Map<String, Object>> columns = mapper.selectTableColumns(TABLE);
        if (columns.isEmpty()) {
            throw BizException.serverError("表不存在：" + TABLE);
        }
        List<String> names = new ArrayList<>();
        for (Map<String, Object> column : columns) {
            String extra = RowValues.text(column.get("extra")).toLowerCase();
            if (extra.contains("auto_increment") || extra.contains("generated")) {
                continue;
            }
            names.add(RowValues.text(column.get("column_name")));
        }
        return names;
    }

    private Object normalizeNumber(Cell cell) {
        BigDecimal number = ExcelSupport.cellDecimal(cell);
        if (number == null) {
            String text = ExcelSupport.cellText(cell);
            return text == null ? null : text;
        }
        if (number.stripTrailingZeros().scale() <= 0) {
            return number.longValue();
        }
        return number.doubleValue();
    }

    private Object normalizeText(Cell cell) {
        String text = ExcelSupport.cellText(cell);
        return text == null ? null : text;
    }
}