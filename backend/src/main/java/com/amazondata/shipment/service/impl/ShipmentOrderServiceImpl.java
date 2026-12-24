package com.amazondata.shipment.service.impl;

import com.amazondata.auth.CurrentUser;
import com.amazondata.common.BizException;
import com.amazondata.common.CsvSupport;
import com.amazondata.common.DynamicSql;
import com.amazondata.common.ExcelSupport;
import com.amazondata.common.RowValues;
import com.amazondata.shipment.dto.ShipmentImportResult;
import com.amazondata.shipment.dto.ShipmentPage;
import com.amazondata.shipment.mapper.ShipmentOrderMapper;
import com.amazondata.shipment.service.ShipmentOrderService;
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
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 发运单信息：列表查询与「sku 维度」文件导入。
 *
 * <p>导入规则：
 * <ol>
 *   <li>只取用户指定的字段（黄色标注列 + 列表展示所需列），其余列忽略；</li>
 *   <li>按「seller_sku + 账号简称」拼接后，与基本信息表 amazon_data.seller_sku_site
 *       匹配（忽略大小写），匹配不上的行不入库；</li>
 *   <li>全量覆盖：导入前清空 amz_shipment_order，再写入本次过滤后的数据；</li>
 *   <li>产品名称不落库，列表查询时关联 amazon_data.name 获取。</li>
 * </ol>
 * 支持 .csv（UTF-8 / GBK 自动识别）与 .xlsx / .xls。</p>
 */
@Service
public class ShipmentOrderServiceImpl implements ShipmentOrderService {

    private static final String TABLE = "amz_shipment_order";

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter DATE_TIME_SLASH = DateTimeFormatter.ofPattern("yyyy/M/d HH:mm:ss");

    /** 表头（归一化后）→ 落库列及其取值方式。 */
    private enum Kind { TEXT, INT, DATE, DATETIME, ARRIVAL_DATE }

    private record Column(String header, String column, Kind kind, int maxLength) {
    }

    private static final List<Column> COLUMNS = List.of(
            new Column("账号简称", "site", Kind.TEXT, 20),
            new Column("account_id", "account_id", Kind.TEXT, 40),
            new Column("发运批号", "shipment_batch_no", Kind.TEXT, 64),
            new Column("平台订单号", "platform_order_no", Kind.TEXT, 64),
            new Column("平台订单号状态", "platform_order_status", Kind.TEXT, 32),
            new Column("物流类型", "logistics_type", Kind.TEXT, 32),
            new Column("发运单号", "shipment_no", Kind.TEXT, 64),
            new Column("物流方式", "logistics_method", Kind.TEXT, 255),
            new Column("发货仓库", "shipping_warehouse", Kind.TEXT, 128),
            new Column("到货仓库", "arrival_warehouse", Kind.TEXT, 64),
            new Column("到货仓库名称", "arrival_warehouse_name", Kind.TEXT, 128),
            new Column("物流单号", "tracking_no", Kind.TEXT, 1000),
            new Column("seller_sku", "seller_sku", Kind.TEXT, 100),
            new Column("实际发运数量", "quantity", Kind.INT, 0),
            new Column("发运单状态", "shipment_status", Kind.TEXT, 64),
            new Column("发运单号生成时间", "shipment_date", Kind.DATE, 0),
            new Column("初始配送时段", "arrival_date", Kind.ARRIVAL_DATE, 0),
            new Column("上架完成时间", "listing_time", Kind.DATETIME, 0),
            new Column("创建时间", "source_create_time", Kind.DATETIME, 0),
            new Column("更新时间", "source_update_time", Kind.DATETIME, 0)
    );

    /** 过滤关联必需的两列表头。 */
    private static final String HEADER_SELLER_SKU = "seller_sku";
    private static final String HEADER_SITE = "账号简称";

    private final ShipmentOrderMapper mapper;
    private final JdbcTemplate jdbcTemplate;
    private final ShipmentArrivalSynchronizer arrivalSynchronizer;

    public ShipmentOrderServiceImpl(ShipmentOrderMapper mapper, JdbcTemplate jdbcTemplate,
                                    ShipmentArrivalSynchronizer arrivalSynchronizer) {
        this.mapper = mapper;
        this.jdbcTemplate = jdbcTemplate;
        this.arrivalSynchronizer = arrivalSynchronizer;
    }

    @Override
    public ShipmentPage page(int page, int pageSize, String search, String status) {
        int current = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), 200);
        String keyword = search == null ? "" : search.trim();
        String statusValue = status == null ? "" : status.trim();
        // 数据权限：运营角色按关联的基本信息表 amazon_data.operation 过滤，管理员/只读不限制
        String scope = CurrentUser.operationScope();

        long total = mapper.count(keyword, statusValue, scope);
        List<Map<String, Object>> rows = total == 0
                ? List.of()
                : mapper.selectPage(keyword, statusValue, scope, size, (current - 1) * size).stream()
                        .map(RowValues::serializeRow)
                        .toList();

        Map<String, Object> summary = mapper.selectSummary(keyword, statusValue, scope);
        Map<String, List<String>> filters = new LinkedHashMap<>();
        filters.put("statuses", mapper.selectStatuses(scope));

        return new ShipmentPage(rows, summary == null ? Map.of() : summary, filters,
                total, current, size, Math.max((total + size - 1) / size, 1));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ShipmentImportResult importExcel(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw BizException.badRequest("请选择要导入的文件");
        }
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
                try (Workbook workbook = ExcelSupport.open(new java.io.ByteArrayInputStream(bytes))) {
                    Sheet sheet = workbook.getSheetAt(0);
                    headers = ExcelSupport.readHeaders(sheet);
                    dataRows = readExcelRows(sheet);
                }
            }
        } catch (IOException ex) {
            throw BizException.serverError("读取上传文件失败：" + ex.getMessage());
        }
        return importTable(headers, dataRows, fileName);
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

    private ShipmentImportResult importTable(List<String> headers, List<List<String>> dataRows, String fileName) {
        // 表头归一化：去掉空格/下划线/标点，兼容「seller_sku」「seller sku」等写法
        Map<String, Integer> headerIndex = new LinkedHashMap<>();
        for (int index = 0; index < headers.size(); index++) {
            String key = ExcelSupport.normalizeHeader(headers.get(index));
            if (!key.isEmpty() && !headerIndex.containsKey(key)) {
                headerIndex.put(key, index);
            }
        }
        Integer sellerSkuIndex = headerIndex.get(ExcelSupport.normalizeHeader(HEADER_SELLER_SKU));
        Integer siteIndex = headerIndex.get(ExcelSupport.normalizeHeader(HEADER_SITE));
        if (sellerSkuIndex == null || siteIndex == null) {
            throw BizException.badRequest("导入文件缺少必需列：「seller_sku」「账号简称」");
        }

        List<String> missingHeaders = new ArrayList<>();
        Map<Column, Integer> columnIndex = new LinkedHashMap<>();
        for (Column column : COLUMNS) {
            Integer index = headerIndex.get(ExcelSupport.normalizeHeader(column.header()));
            if (index == null) {
                missingHeaders.add(column.header());
            } else {
                columnIndex.put(column, index);
            }
        }

        // 基本信息表 seller_sku_site（小写）集合，用于过滤
        Set<String> validKeys = new HashSet<>();
        for (String value : mapper.selectSellerSkuSites()) {
            if (value != null && !value.trim().isEmpty()) {
                validKeys.add(value.trim().toLowerCase(Locale.ROOT));
            }
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        int totalRows = 0;
        int skippedUnmatched = 0;
        int skippedMissingSku = 0;
        Set<String> shipmentNos = new HashSet<>();

        for (List<String> raw : dataRows) {
            if (isBlankRow(raw)) {
                continue;
            }
            totalRows++;
            String sellerSku = textAt(raw, sellerSkuIndex);
            String site = textAt(raw, siteIndex);
            String key = (sellerSku + site).toLowerCase(Locale.ROOT);
            if (sellerSku.isEmpty() || site.isEmpty()) {
                skippedMissingSku++;
                continue;
            }
            if (!validKeys.contains(key)) {
                skippedUnmatched++;
                continue;
            }

            Map<String, Object> dbRow = new LinkedHashMap<>();
            for (Map.Entry<Column, Integer> entry : columnIndex.entrySet()) {
                Column column = entry.getKey();
                String text = textAt(raw, entry.getValue());
                Object value = switch (column.kind()) {
                    case TEXT -> text.isEmpty() ? null : truncate(text, column.maxLength());
                    case INT -> parseInteger(text);
                    case DATE -> parseDate(text);
                    case ARRIVAL_DATE -> parseArrivalDate(text);
                    case DATETIME -> parseDateTime(text);
                };
                if (value != null) {
                    dbRow.put(column.column(), value);
                }
            }
            if (dbRow.containsKey("shipment_no")) {
                shipmentNos.add(String.valueOf(dbRow.get("shipment_no")));
            }
            // 入参表头必须保留 seller_sku 与 site（关联键），即便上面已经解析过
            dbRow.putIfAbsent("seller_sku", truncate(sellerSku, 100));
            dbRow.putIfAbsent("site", truncate(site, 20));
            rows.add(dbRow);
        }

        // 全量覆盖：先清空再写入
        int deleted = mapper.deleteAll();
        int inserted = rows.isEmpty() ? 0 : DynamicSql.insertRows(jdbcTemplate, TABLE, rows);
        // 写入后按最新备货表时效字段重算到货日与在途天数
        int arrivalUpdated = arrivalSynchronizer.syncFromStock();

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("total_rows", totalRows);
        stats.put("inserted_rows", inserted);
        stats.put("deleted_rows", deleted);
        stats.put("skipped_unmatched_rows", skippedUnmatched);
        stats.put("skipped_missing_sku", skippedMissingSku);
        stats.put("shipment_count", shipmentNos.size());
        stats.put("arrival_updated_rows", arrivalUpdated);

        String message = String.format(
                "发运单导入完成：读取 %d 行，匹配基本信息表入库 %d 行（%d 个发运单号），未匹配过滤 %d 行，缺少关键字段 %d 行",
                totalRows, inserted, shipmentNos.size(), skippedUnmatched, skippedMissingSku);
        return new ShipmentImportResult(stats, missingHeaders, message);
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

    private Integer parseInteger(String text) {
        if (text.isEmpty()) {
            return null;
        }
        String cleaned = text.replace(",", "").trim();
        try {
            return (int) Math.round(Double.parseDouble(cleaned));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /** 日期字段：取文本前 10 位解析，如「发运单号生成时间」的日期部分。 */
    private java.sql.Date parseDate(String text) {
        if (text.isEmpty()) {
            return null;
        }
        String candidate = text.length() > 10 ? text.substring(0, 10) : text;
        java.time.LocalDate date = ExcelSupport.parseDate(candidate);
        return date == null ? null : java.sql.Date.valueOf(date);
    }

    /**
     * 到货日：取「初始配送时段」的开始日期，兼容单日（2027/1/21）与区间（2027-01-24 至 2027-01-30）。
     */
    private java.sql.Date parseArrivalDate(String text) {
        if (text.isEmpty()) {
            return null;
        }
        String cleaned = text.replace('/', '-').trim();
        // 区间取第一个日期：按「至」或空白切分
        String[] parts = cleaned.split("\\s*(至|~|到)\\s*|\\s+");
        for (String part : parts) {
            String candidate = part.trim();
            if (candidate.length() >= 8) {
                java.time.LocalDate date = ExcelSupport.parseDate(candidate);
                if (date != null) {
                    return java.sql.Date.valueOf(date);
                }
            }
        }
        return null;
    }

    /** 时间字段：解析 yyyy-MM-dd HH:mm:ss / yyyy/M/d HH:mm:ss，失败时按日期取零点。 */
    private java.sql.Timestamp parseDateTime(String text) {
        if (text.isEmpty()) {
            return null;
        }
        String value = text.replace("\t", "").trim();
        if (value.length() > 19) {
            value = value.substring(0, 19);
        }
        for (DateTimeFormatter formatter : List.of(DATE_TIME, DATE_TIME_SLASH)) {
            try {
                return java.sql.Timestamp.valueOf(LocalDateTime.parse(value, formatter));
            } catch (DateTimeParseException ignored) {
                // 尝试下一种写法
            }
        }
        java.time.LocalDate date = ExcelSupport.parseDate(value);
        return date == null ? null : java.sql.Timestamp.valueOf(date.atStartOfDay());
    }
}
