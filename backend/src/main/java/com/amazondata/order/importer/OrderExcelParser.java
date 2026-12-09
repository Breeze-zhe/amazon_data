package com.amazondata.order.importer;

import com.amazondata.common.BizException;
import com.amazondata.common.ExcelSupport;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 订单工作簿解析：表头校验、逐行校验、分组聚合（账号 + ASIN+国家 + 下单日）。
 *
 * <p>与旧系统保持一致的校验口径：必填列、ASIN+站点 / ASIN+国家 一致性、
 * 数值范围、金额两位小数、多状态合并为 Mixed。</p>
 */
@Component
public class OrderExcelParser {

    /** Excel 表头 → 数据库字段 */
    private static final Map<String, String> HEADERS = new LinkedHashMap<>();

    private static final List<String> OPTIONAL_FIELDS = List.of("asin_site", "product_name", "asin_country");

    private static final Map<String, Integer> LIMITS = new LinkedHashMap<>();

    private static final BigDecimal AMOUNT_LIMIT = new BigDecimal("10000000000");

    private static final BigDecimal UINT_MAX = new BigDecimal("4294967295");

    static {
        HEADERS.put("账号", "account");
        HEADERS.put("ASIN", "asin");
        HEADERS.put("ASIN+站点", "asin_site");
        HEADERS.put("国家", "country");
        HEADERS.put("中文名", "product_name");
        HEADERS.put("辅助列", "asin_country");
        HEADERS.put("下单时间", "order_day");
        HEADERS.put("包裹数量", "package_count");
        HEADERS.put("sku数量", "sku_count");
        HEADERS.put("平台订单状态", "order_status");
        HEADERS.put("订单总金额(元)", "total_amount_cny");

        LIMITS.put("account", 32);
        LIMITS.put("asin", 20);
        LIMITS.put("asin_site", 64);
        LIMITS.put("country", 100);
        LIMITS.put("product_name", 255);
        LIMITS.put("asin_country", 512);
        LIMITS.put("order_status", 32);
    }

    /** 解析首个工作表，返回逐行记录（未聚合）。 */
    public List<Map<String, Object>> parse(Workbook workbook) {
        Sheet sheet = workbook.getSheetAt(0);
        List<String> headers = ExcelSupport.readHeaders(sheet);
        Map<String, Integer> lookup = new LinkedHashMap<>();
        for (int index = 0; index < headers.size(); index++) {
            String key = headerKey(headers.get(index));
            if (key.isEmpty()) {
                continue;
            }
            if (lookup.containsKey(key)) {
                throw BizException.badRequest("表头重复：" + headers.get(index));
            }
            lookup.put(key, index);
        }

        Map<String, Integer> mapping = new LinkedHashMap<>();
        List<String> missing = new ArrayList<>();
        for (Map.Entry<String, String> entry : HEADERS.entrySet()) {
            Integer index = lookup.get(headerKey(entry.getKey()));
            if (index == null) {
                if (!OPTIONAL_FIELDS.contains(entry.getValue())) {
                    missing.add(entry.getKey());
                }
            } else {
                mapping.put(entry.getValue(), index);
            }
        }
        if (!missing.isEmpty()) {
            throw BizException.badRequest("缺少表头：" + String.join("、", missing));
        }

        List<Map<String, Object>> records = new ArrayList<>();
        for (int rowIndex = sheet.getFirstRowNum() + 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
            Row row = sheet.getRow(rowIndex);
            if (ExcelSupport.isEmptyRow(row)) {
                continue;
            }
            try {
                records.add(parseRow(row, mapping, workbook));
            } catch (BizException ex) {
                throw BizException.badRequest("Excel 第 " + (rowIndex + 1) + " 行：" + ex.getMessage());
            }
        }
        if (records.isEmpty()) {
            throw BizException.badRequest("文件没有可导入的数据");
        }
        return records;
    }

    private Map<String, Object> parseRow(Row row, Map<String, Integer> mapping, Workbook workbook) {
        Map<String, Object> raw = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : mapping.entrySet()) {
            raw.put(entry.getKey(), row.getCell(entry.getValue()));
        }

        Map<String, Object> record = new LinkedHashMap<>();
        for (String field : LIMITS.keySet()) {
            record.put(field, text(raw.get(field)));
        }
        for (String field : List.of("account", "asin", "country", "order_status")) {
            if (text(record.get(field)).isEmpty()) {
                throw BizException.badRequest(labelOf(field) + "不能为空");
            }
        }
        record.put("asin", text(record.get("asin")).toUpperCase());

        for (String field : List.of("asin_country", "asin_site")) {
            String expected = "asin_country".equals(field)
                    ? text(record.get("asin")) + text(record.get("country"))
                    : text(record.get("asin")) + text(record.get("account"));
            String provided = text(record.get(field));
            if (!provided.isEmpty() && !provided.equals(expected)) {
                throw BizException.badRequest(labelOf(field) + "与 ASIN、国家或账号不一致");
            }
            record.put(field, expected);
        }
        for (Map.Entry<String, Integer> entry : LIMITS.entrySet()) {
            String value = text(record.get(entry.getKey()));
            if (value.length() > entry.getValue()) {
                throw BizException.badRequest(entry.getKey() + " 超过 " + entry.getValue() + " 字符");
            }
        }

        record.put("order_day", parseOrderDay(raw.get("order_day"), workbook));

        Object packageCell = raw.get("package_count");
        Object skuCell = raw.get("sku_count");
        Object amountCell = raw.get("total_amount_cny");
        record.put("package_count", parseUnsigned(packageCell, "包裹数量"));
        record.put("sku_count", parseUnsigned(skuCell, "sku数量"));
        record.put("total_amount_cny", parseAmount(amountCell));
        return record;
    }

    private LocalDate parseOrderDay(Object cellValue, Workbook workbook) {
        if (!(cellValue instanceof Cell cell)) {
            throw BizException.badRequest("下单时间无效");
        }
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            type = cell.getCachedFormulaResultType();
        }
        if (type == CellType.NUMERIC) {
            double number = cell.getNumericCellValue();
            if (number < 1) {
                throw BizException.badRequest("下单时间无效");
            }
            LocalDate date = DateUtil.getLocalDateTime(number).toLocalDate();
            if (date.getYear() < 1000) {
                throw BizException.badRequest("下单时间超出数据库日期范围");
            }
            return date;
        }
        String text = ExcelSupport.cellText(cell);
        if (text == null) {
            throw BizException.badRequest("下单时间无效");
        }
        String normalized = text.replace('/', '-');
        LocalDate date;
        try {
            date = LocalDate.parse(normalized.length() > 10 ? normalized.substring(0, 10) : normalized);
        } catch (DateTimeParseException ex) {
            throw BizException.badRequest("下单时间无效");
        }
        if (date.getYear() < 1000) {
            throw BizException.badRequest("下单时间超出数据库日期范围");
        }
        return date;
    }

    private long parseUnsigned(Object cellValue, String label) {
        BigDecimal number = cellValue instanceof Cell cell ? ExcelSupport.cellDecimal(cell) : null;
        if (number == null) {
            throw BizException.badRequest(label + " 必须为字段范围内的非负整数");
        }
        BigDecimal normalized = number.stripTrailingZeros();
        if (normalized.scale() > 0 || normalized.signum() < 0 || normalized.compareTo(UINT_MAX) > 0) {
            throw BizException.badRequest(label + " 必须为字段范围内的非负整数");
        }
        return normalized.longValue();
    }

    private BigDecimal parseAmount(Object cellValue) {
        BigDecimal number = cellValue instanceof Cell cell ? ExcelSupport.cellDecimal(cell) : null;
        if (number == null || !isFinite(number)) {
            throw BizException.badRequest("订单总金额 必须为有效数字");
        }
        BigDecimal normalized = number.stripTrailingZeros();
        if (normalized.abs().compareTo(AMOUNT_LIMIT) >= 0 || normalized.scale() > 2) {
            throw BizException.badRequest("订单总金额须在字段范围内且最多两位小数");
        }
        return normalized.setScale(2, RoundingMode.UNNECESSARY);
    }

    private boolean isFinite(BigDecimal value) {
        return value != null;
    }

    /**
     * 按「账号 + ASIN+国家 + 下单日」合并，多状态标记为 Mixed。
     */
    public List<Map<String, Object>> aggregate(List<Map<String, Object>> records) {
        Map<String, Map<String, Object>> groups = new LinkedHashMap<>();
        Map<String, java.util.Set<String>> statuses = new LinkedHashMap<>();

        for (Map<String, Object> record : records) {
            String key = text(record.get("account")).toLowerCase() + "|"
                    + text(record.get("asin_country")).toLowerCase() + "|"
                    + record.get("order_day");
            Map<String, Object> group = groups.get(key);
            if (group == null) {
                group = new LinkedHashMap<>(record);
                group.put("package_count", 0L);
                group.put("sku_count", 0L);
                group.put("total_amount_cny", new BigDecimal("0.00"));
                groups.put(key, group);
                statuses.put(key, new java.util.LinkedHashSet<>());
            }
            statuses.get(key).add(text(record.get("order_status")).replaceAll("\\s+", "").toLowerCase());
            group.put("package_count", (long) group.get("package_count") + (long) record.get("package_count"));
            group.put("sku_count", (long) group.get("sku_count") + (long) record.get("sku_count"));
            group.put("total_amount_cny", ((BigDecimal) group.get("total_amount_cny"))
                    .add((BigDecimal) record.get("total_amount_cny")));
            if (text(group.get("product_name")).isEmpty() && !text(record.get("product_name")).isEmpty()) {
                group.put("product_name", record.get("product_name"));
            }
        }

        List<Map<String, Object>> result = new ArrayList<>();
        for (Map.Entry<String, Map<String, Object>> entry : groups.entrySet()) {
            Map<String, Object> group = entry.getValue();
            if (statuses.get(entry.getKey()).size() > 1) {
                group.put("order_status", "Mixed");
            }
            long packageCount = (long) group.get("package_count");
            long skuCount = (long) group.get("sku_count");
            BigDecimal amount = (BigDecimal) group.get("total_amount_cny");
            if (packageCount > 4294967295L || skuCount > 4294967295L
                    || amount.abs().compareTo(AMOUNT_LIMIT) >= 0) {
                throw BizException.badRequest("合并后数值超出数据库范围："
                        + group.get("account") + " / " + group.get("asin_country") + " / " + group.get("order_day"));
            }
            result.add(group);
        }
        return result;
    }

    private String headerKey(String value) {
        return text(value).replaceAll("\\s+", "").toLowerCase()
                .replace('＋', '+').replace('（', '(').replace('）', ')');
    }

    private String text(Object value) {
        if (value instanceof Cell cell) {
            String text = ExcelSupport.cellText(cell);
            return text == null ? "" : text;
        }
        return value == null ? "" : String.valueOf(value).trim();
    }

    private String labelOf(String field) {
        return HEADERS.entrySet().stream()
                .filter(entry -> entry.getValue().equals(field))
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse(field);
    }
}