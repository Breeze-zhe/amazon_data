package com.amazondata.stock.importer;

import com.amazondata.common.BizException;
import com.amazondata.common.DynamicSql;
import com.amazondata.common.ExcelSupport;
import com.amazondata.common.RowValues;
import com.amazondata.stock.dto.StockImportResult;
import com.amazondata.stock.mapper.StockDataMapper;
import com.amazondata.shipment.service.ShipmentArrivalSynchronizer;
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
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 备货需求 Excel 导入：每周一份文件（成都第二梯队备货需求_YYMMDD.xlsx），只读第一个工作表。
 *
 * <p>周次从文件名里的 6 位日期解析（如 261215 → 2026-12-15 → 2026W51），
 * 与看板周列标签一致。同一周重复导入时先删该周旧数据再插入，保证幂等。</p>
 *
 * <p>命名约定：数据库列 snake_case，代码内字段 camelCase。</p>
 */
@Service
public class StockExcelImporter {

    private static final String TABLE = "stock_data";

    /** 文件名中的 6 位日期：成都第二梯队备货需求_261215.xlsx */
    private static final Pattern FILE_DATE = Pattern.compile("(\\d{6})");

    /** Excel 表头 → 代码字段（camelCase） */
    private static final Map<String, String> HEADER_TO_FIELD = new LinkedHashMap<>();

    /** 数值字段：按数字解析，解析失败写 null。 */
    private static final Set<String> NUMERIC_FIELDS = Set.of(
            "availableInventory", "inTransit", "pendingOrder", "adjustmentAmount",
            "overdueReassignment", "stockQuantity", "otherQuantity",
            "weightedSales", "supportDays", "sellableDays", "predictedDailySales",
            "predictedSupportDays", "avgLeadTime", "adjustedSupportDays",
            "grossWeight", "boxQuantity", "boxWeight", "minOrderQuantity",
            "statusDays", "seaQuantity", "airQuantity",
            "airArrivalDays", "fastSeaArrivalDays", "expressArrivalDays");

    /** camelCase → snake_case 数据库列 */
    private static final Map<String, String> FIELD_TO_COLUMN = new LinkedHashMap<>();

    static {
        // ---- 标识与 SKU 属性 ----
        HEADER_TO_FIELD.put("seller_sku", "sellerSku");
        HEADER_TO_FIELD.put("site", "site");
        HEADER_TO_FIELD.put("group_name", "groupName");
        HEADER_TO_FIELD.put("account_name", "accountName");
        HEADER_TO_FIELD.put("账号", "account");
        HEADER_TO_FIELD.put("account_id", "accountId");
        HEADER_TO_FIELD.put("销售", "salesperson");
        HEADER_TO_FIELD.put("fnsku", "fnsku");
        HEADER_TO_FIELD.put("asin", "asin");
        HEADER_TO_FIELD.put("erp_sku", "erpSku");
        HEADER_TO_FIELD.put("新品/老品", "productType");
        HEADER_TO_FIELD.put("站点分类", "siteCategory");
        HEADER_TO_FIELD.put("标识", "mark");
        HEADER_TO_FIELD.put("if_product_attr", "productAttr");
        HEADER_TO_FIELD.put("fba_size_catalog", "fbaSizeCatalog");
        HEADER_TO_FIELD.put("库容等级", "capacityLevel");
        HEADER_TO_FIELD.put("品名", "productName");

        // ---- 库存与在途（看板核心四指标）----
        HEADER_TO_FIELD.put("厚街待建单数量", "pendingOrder");
        HEADER_TO_FIELD.put("FBA可用库存", "availableInventory");
        HEADER_TO_FIELD.put("国际在途", "inTransit");
        HEADER_TO_FIELD.put("调整量d待备货数量", "adjustmentAmount");
        HEADER_TO_FIELD.put("货件超期关闭等待改派数量", "overdueReassignment");

        // ---- 销量与天数 ----
        HEADER_TO_FIELD.put("加权销量", "weightedSales");
        HEADER_TO_FIELD.put("可支撑天数", "supportDays");
        HEADER_TO_FIELD.put("可售卖天数", "sellableDays");
        HEADER_TO_FIELD.put("销售预判加权日均销量", "predictedDailySales");
        HEADER_TO_FIELD.put("交期均值", "avgLeadTime");
        HEADER_TO_FIELD.put("头程配送方式", "firstLegMethod");
        HEADER_TO_FIELD.put("空运到货天数", "airArrivalDays");
        HEADER_TO_FIELD.put("快海到货天数", "fastSeaArrivalDays");
        HEADER_TO_FIELD.put("快递到货天数", "expressArrivalDays");

        // ---- 备货建议 ----
        HEADER_TO_FIELD.put("销售判断是否运营", "salesJudgeOperation");
        HEADER_TO_FIELD.put("销售建议头程方式", "stockingMethod");
        HEADER_TO_FIELD.put("销售建议备货数量", "stockQuantity");
        HEADER_TO_FIELD.put("销售建议空运数量", "seaQuantity");
        HEADER_TO_FIELD.put("销售建议其他运输方式数量", "otherQuantity");

        // ---- 包装信息 ----
        HEADER_TO_FIELD.put("毛重/kg", "grossWeight");
        HEADER_TO_FIELD.put("单品尺寸", "dimensions");
        HEADER_TO_FIELD.put("装箱数量", "boxQuantity");
        HEADER_TO_FIELD.put("装箱尺寸", "boxDimensions");
        HEADER_TO_FIELD.put("整箱重量", "boxWeight");
        HEADER_TO_FIELD.put("最小起订量", "minOrderQuantity");
        HEADER_TO_FIELD.put("货源状态", "supplyStatus");
        HEADER_TO_FIELD.put("是否运营", "isOperation");
        HEADER_TO_FIELD.put("旺季月份", "peakMonths");

        // ---- camelCase → snake_case ----
        FIELD_TO_COLUMN.put("sellerSku", "seller_sku");
        FIELD_TO_COLUMN.put("site", "site");
        FIELD_TO_COLUMN.put("groupName", "group_name");
        FIELD_TO_COLUMN.put("accountName", "account_name");
        FIELD_TO_COLUMN.put("account", "account");
        FIELD_TO_COLUMN.put("accountId", "account_id");
        FIELD_TO_COLUMN.put("salesperson", "salesperson");
        FIELD_TO_COLUMN.put("fnsku", "fnsku");
        FIELD_TO_COLUMN.put("asin", "asin");
        FIELD_TO_COLUMN.put("erpSku", "erp_sku");
        FIELD_TO_COLUMN.put("productType", "product_type");
        FIELD_TO_COLUMN.put("siteCategory", "site_category");
        FIELD_TO_COLUMN.put("mark", "mark");
        FIELD_TO_COLUMN.put("productAttr", "product_attr");
        FIELD_TO_COLUMN.put("fbaSizeCatalog", "fba_size_catalog");
        FIELD_TO_COLUMN.put("capacityLevel", "capacity_level");
        FIELD_TO_COLUMN.put("productName", "product_name");
        FIELD_TO_COLUMN.put("pendingOrder", "pending_order");
        FIELD_TO_COLUMN.put("availableInventory", "available_inventory");
        FIELD_TO_COLUMN.put("inTransit", "in_transit");
        FIELD_TO_COLUMN.put("adjustmentAmount", "adjustment_amount");
        FIELD_TO_COLUMN.put("overdueReassignment", "overdue_reassignment");
        FIELD_TO_COLUMN.put("weightedSales", "weighted_sales");
        FIELD_TO_COLUMN.put("supportDays", "support_days");
        FIELD_TO_COLUMN.put("sellableDays", "sellable_days");
        FIELD_TO_COLUMN.put("predictedDailySales", "predicted_daily_sales");
        FIELD_TO_COLUMN.put("predictedSupportDays", "predicted_support_days");
        FIELD_TO_COLUMN.put("avgLeadTime", "avg_lead_time");
        FIELD_TO_COLUMN.put("firstLegMethod", "first_leg_method");
        FIELD_TO_COLUMN.put("airArrivalDays", "air_arrival_days");
        FIELD_TO_COLUMN.put("fastSeaArrivalDays", "fast_sea_arrival_days");
        FIELD_TO_COLUMN.put("expressArrivalDays", "express_arrival_days");
        FIELD_TO_COLUMN.put("salesJudgeOperation", "sales_judge_operation");
        FIELD_TO_COLUMN.put("stockingMethod", "stocking_method");
        FIELD_TO_COLUMN.put("stockQuantity", "stock_quantity");
        FIELD_TO_COLUMN.put("seaQuantity", "sea_quantity");
        FIELD_TO_COLUMN.put("airQuantity", "air_quantity");
        FIELD_TO_COLUMN.put("otherQuantity", "other_quantity");
        FIELD_TO_COLUMN.put("adjustedSupportDays", "adjusted_support_days");
        FIELD_TO_COLUMN.put("grossWeight", "gross_weight");
        FIELD_TO_COLUMN.put("dimensions", "dimensions");
        FIELD_TO_COLUMN.put("boxQuantity", "box_quantity");
        FIELD_TO_COLUMN.put("boxDimensions", "box_dimensions");
        FIELD_TO_COLUMN.put("boxWeight", "box_weight");
        FIELD_TO_COLUMN.put("minOrderQuantity", "min_order_quantity");
        FIELD_TO_COLUMN.put("supplyStatus", "supply_status");
        FIELD_TO_COLUMN.put("isOperation", "is_operation");
        FIELD_TO_COLUMN.put("peakMonths", "peak_months");
    }

    private final StockDataMapper mapper;
    private final JdbcTemplate jdbcTemplate;
    private final ShipmentArrivalSynchronizer shipmentArrivalSynchronizer;

    public StockExcelImporter(StockDataMapper mapper, JdbcTemplate jdbcTemplate,
                              ShipmentArrivalSynchronizer shipmentArrivalSynchronizer) {
        this.mapper = mapper;
        this.jdbcTemplate = jdbcTemplate;
        this.shipmentArrivalSynchronizer = shipmentArrivalSynchronizer;
    }

    @Transactional(rollbackFor = Exception.class)
    public StockImportResult importFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw BizException.badRequest("请选择要导入的 Excel 文件");
        }
        String fileName = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        try (Workbook workbook = ExcelSupport.open(file.getInputStream())) {
            return importWorkbook(workbook, fileName);
        } catch (IOException ex) {
            throw BizException.serverError("读取上传文件失败：" + ex.getMessage());
        }
    }

    private StockImportResult importWorkbook(Workbook workbook, String fileName) {
        LocalDate stockDate = parseDateFromFileName(fileName);
        int year = stockDate.get(IsoFields.WEEK_BASED_YEAR);
        int week = stockDate.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
        String weekLabel = String.format("%dW%02d", year, week);

        // 只读第一个工作表：Sheet2 是 Sheet1 的子集，读两个会产生重复行
        Sheet sheet = workbook.getSheetAt(0);
        List<String> headers = ExcelSupport.readHeaders(sheet);
        Map<String, String> headerIndex = ExcelSupport.headerIndex(headers);

        Map<String, String> fieldToHeader = new LinkedHashMap<>();
        List<String> missingHeaders = new ArrayList<>();
        for (Map.Entry<String, String> entry : HEADER_TO_FIELD.entrySet()) {
            String actual = headerIndex.get(ExcelSupport.normalizeHeader(entry.getKey()));
            if (actual == null) {
                missingHeaders.add(entry.getKey());
            } else {
                fieldToHeader.put(entry.getValue(), actual);
            }
        }
        if (!fieldToHeader.containsKey("sellerSku")) {
            throw BizException.badRequest("导入文件缺少 seller_sku 表头");
        }

        List<String> stockColumns = insertableColumns();
        for (String required : List.of("seller_sku", "stock_date")) {
            if (!stockColumns.contains(required)) {
                throw BizException.serverError("stock_data 表缺少字段: " + required);
            }
        }

        // 收集 SKU，关联 amazon_data.id（关联不上也照常入库，data_id 留空）
        int skuIndex = headers.indexOf(fieldToHeader.get("sellerSku"));
        List<String> skus = new ArrayList<>();
        Set<String> seenSkus = new LinkedHashSet<>();
        for (int rowIndex = sheet.getFirstRowNum() + 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
            Row row = sheet.getRow(rowIndex);
            if (ExcelSupport.isEmptyRow(row)) {
                continue;
            }
            String sku = RowValues.text(ExcelSupport.cellText(row.getCell(skuIndex)));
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

        // 同一周重复导入：先清该周旧数据，保证幂等
        int replaced = mapper.deleteByWeek(weekLabel);

        List<Map<String, Object>> rows = new ArrayList<>();
        int skippedMissingSku = 0;
        int skippedEmptyRows = 0;
        int totalRows = 0;
        int unmatched = 0;

        for (int rowIndex = sheet.getFirstRowNum() + 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
            Row row = sheet.getRow(rowIndex);
            if (ExcelSupport.isEmptyRow(row)) {
                continue;
            }
            totalRows++;
            String sku = RowValues.text(ExcelSupport.cellText(row.getCell(skuIndex)));
            if (sku.isEmpty()) {
                skippedMissingSku++;
                continue;
            }

            Map<String, Object> dbRow = new LinkedHashMap<>();
            dbRow.put("seller_sku", truncate(sku, 500));
            dbRow.put("stock_date", stockDate);
            dbRow.put("stock_year", year);
            dbRow.put("stock_week", week);
            dbRow.put("week_label", weekLabel);
            dbRow.put("source_file", truncate(fileName, 255));

            Long dataId = skuToDataId.get(sku);
            if (dataId != null) {
                dbRow.put("data_id", String.valueOf(dataId));
            } else {
                unmatched++;
            }

            int dataFieldCount = 0;
            for (Map.Entry<String, String> entry : fieldToHeader.entrySet()) {
                String field = entry.getKey();
                if ("sellerSku".equals(field)) {
                    continue;
                }
                String column = FIELD_TO_COLUMN.get(field);
                if (column == null || !stockColumns.contains(column)) {
                    continue;
                }
                int index = headers.indexOf(entry.getValue());
                Cell cell = row.getCell(index);
                Object value = NUMERIC_FIELDS.contains(field)
                        ? normalizeNumber(cell)
                        : truncate(normalizeText(cell), columnLength(column));
                if (value != null && !"".equals(value)) {
                    dbRow.put(column, value);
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

        // 备货表导入完成后，按最新备货时效字段重算发运单的到货日与在途天数
        int shipmentUpdated = shipmentArrivalSynchronizer.syncFromStock();

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("total_rows", totalRows);
        stats.put("inserted_rows", inserted);
        stats.put("replaced_rows", replaced);
        stats.put("skipped_missing_sku", skippedMissingSku);
        stats.put("skipped_empty_rows", skippedEmptyRows);
        stats.put("unmatched_products", unmatched);
        stats.put("shipment_updated_rows", shipmentUpdated);

        String message = String.format("已导入 %s（%s）：写入 %d 条，更新发运单到货时间 %d 条",
                weekLabel, stockDate, inserted, shipmentUpdated);
        return new StockImportResult(stats, missingHeaders, stockDate.toString(), message);
    }

    /** 从文件名解析备货日期：成都第二梯队备货需求_261215.xlsx → 2026-12-15 */
    private LocalDate parseDateFromFileName(String fileName) {
        Matcher matcher = FILE_DATE.matcher(fileName);
        String last = null;
        while (matcher.find()) {
            last = matcher.group(1);
        }
        if (last != null) {
            try {
                return LocalDate.parse(last, DateTimeFormatter.ofPattern("yyMMdd"));
            } catch (DateTimeParseException ignored) {
                // 落到下面统一抛错
            }
        }
        throw BizException.badRequest(
                "无法从文件名解析备货日期，请保持「成都第二梯队备货需求_YYMMDD.xlsx」格式，当前文件名：" + fileName);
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

    /** 按列给出文本长度上限，避免超长写入失败。 */
    private int columnLength(String column) {
        return switch (column) {
            case "seller_sku", "mark" -> 500;
            case "product_name", "source_file" -> 255;
            case "account_name", "erp_sku", "dimensions", "box_dimensions" -> 100;
            case "asin" -> 20;
            case "fnsku", "group_name", "salesperson", "account_id", "site_category",
                 "product_attr", "fba_size_catalog", "peak_months" -> 50;
            case "stocking_method", "first_leg_method", "supply_status", "stock_status" -> 30;
            case "account" -> 32;
            default -> 20;
        };
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private Object normalizeNumber(Cell cell) {
        BigDecimal number = ExcelSupport.cellDecimal(cell);
        if (number == null) {
            return null;
        }
        if (number.stripTrailingZeros().scale() <= 0) {
            return number.longValue();
        }
        return number.doubleValue();
    }

    private String normalizeText(Cell cell) {
        String text = ExcelSupport.cellText(cell);
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        // Excel 公式错误值（#DIV/0!、#N/A、#REF! 等）不入库
        if (trimmed.startsWith("#")) {
            return null;
        }
        return trimmed.isEmpty() ? null : trimmed;
    }
}
