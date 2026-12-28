package com.amazondata.order.importer;

import com.amazondata.common.BizException;
import com.amazondata.common.CountryNames;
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
 * 订单工作簿解析。
 *
 * <p>只读取以下列，其余列一律忽略（导出文件常有 140+ 列）：</p>
 * <ul>
 *   <li>必填：账号、ASIN、下单时间、包裹数量、sku数量、平台状态；可选：国家、产品总金额(元)</li>
 * </ul>
 *
 * <p>逐条入库规则：</p>
 * <ol>
 *   <li>国家由账号最后一个字母确定（与基本信息表 country 列对应），再以 ASIN + 国家中文名关联基本信息表；
 *       末位字母无法匹配国家、且文件「国家」列也无法识别时，跳过该行不导入；</li>
 *   <li>下单时间只取日期部分，丢弃时分秒；</li>
 *   <li>ASIN 单元格含逗号时按逗号拆开，拆出几个就生成几条记录；</li>
 *   <li>sku数量同样按逗号拆开，与 ASIN 按下标一一对应；缺位按 1 处理。</li>
 * </ol>
 */
@Component
public class OrderExcelParser {

    /** 解析结果：可继续入库的记录 + 因国家无法匹配而跳过的行数。 */
    public record ParseOutcome(List<Map<String, Object>> records, int skippedCountryRows) {
    }

    /** Excel 表头 → 数据库字段 */
    private static final Map<String, String> HEADERS = new LinkedHashMap<>();

    /**
     * 表头别名：同一含义在不同导出批次里写法不一样（如「平台状态」与「平台订单状态」）。
     * key 为归一化后的表头，value 为 HEADERS 里的标准表头。
     */
    private static final Map<String, String> HEADER_ALIASES = new LinkedHashMap<>();

    /** 缺失时不影响导入的列；其余均为必填列。 */
    private static final List<String> OPTIONAL_FIELDS = List.of("country", "total_amount_cny");

    private static final Map<String, Integer> LIMITS = new LinkedHashMap<>();

    private static final BigDecimal AMOUNT_LIMIT = new BigDecimal("10000000000");

    private static final BigDecimal UINT_MAX = new BigDecimal("4294967295");

    static {
        HEADERS.put("账号", "account");
        HEADERS.put("ASIN", "asin");
        HEADERS.put("下单时间", "order_day");
        HEADERS.put("包裹数量", "package_count");
        HEADERS.put("sku数量", "sku_count");
        HEADERS.put("平台订单状态", "order_status");
        HEADERS.put("产品总金额(元)", "total_amount_cny");
        HEADERS.put("国家", "country");

        // 平台状态的旧写法；金额列的其它叫法
        HEADER_ALIASES.put("平台状态", "平台订单状态");
        HEADER_ALIASES.put("订单总金额(元)", "产品总金额(元)");
        HEADER_ALIASES.put("SKU数量", "sku数量");
        HEADER_ALIASES.put("店铺账号", "账号");

        LIMITS.put("account", 32);
        LIMITS.put("asin", 20);
        LIMITS.put("country", 100);
        LIMITS.put("asin_country", 512);
        LIMITS.put("order_status", 32);
    }

    /** 解析首个工作表。 */
    public List<Map<String, Object>> parse(Workbook workbook) {
        return parse(workbook, Map.of()).records();
    }

    /**
     * 解析首个工作表。
     *
     * @param countryByLetter 账号末位字母 → 中文国家名（来自基本信息表 country / country_name 列）。
     *                        国家优先按账号末位字母确定，无法识别时才兜底读取文件「国家」列；
     *                        仍无法匹配的行直接跳过，不导入。
     */
    public ParseOutcome parse(Workbook workbook, Map<String, String> countryByLetter) {
        Sheet sheet = workbook.getSheetAt(0);
        List<String> headers = ExcelSupport.readHeaders(sheet);
        Map<String, Integer> lookup = new LinkedHashMap<>();
        for (int index = 0; index < headers.size(); index++) {
            String key = headerKey(headers.get(index));
            if (key.isEmpty()) {
                continue;
            }
            // 先按别名归一，再登记标准表头，兼容「平台状态」这类旧写法
            String canonical = HEADER_ALIASES.getOrDefault(key, key);
            String canonicalKey = headerKey(canonical);
            lookup.putIfAbsent(canonicalKey, index);
            lookup.putIfAbsent(key, index);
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
        int skippedCountryRows = 0;
        for (int rowIndex = sheet.getFirstRowNum() + 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
            Row row = sheet.getRow(rowIndex);
            if (ExcelSupport.isEmptyRow(row)) {
                continue;
            }
            try {
                List<Map<String, Object>> parsed = parseRow(row, mapping, workbook, countryByLetter);
                if (parsed.isEmpty()) {
                    skippedCountryRows++;
                } else {
                    records.addAll(parsed);
                }
            } catch (BizException ex) {
                throw BizException.badRequest("Excel 第 " + (rowIndex + 1) + " 行：" + ex.getMessage());
            }
        }
        if (records.isEmpty()) {
            throw BizException.badRequest("文件没有可导入的数据");
        }
        return new ParseOutcome(records, skippedCountryRows);
    }

    /**
     * 解析一行；ASIN 含逗号时拆成多条。
     */
    private List<Map<String, Object>> parseRow(Row row, Map<String, Integer> mapping, Workbook workbook,
                                               Map<String, String> countryByLetter) {
        Map<String, Object> raw = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : mapping.entrySet()) {
            raw.put(entry.getKey(), row.getCell(entry.getValue()));
        }

        String account = text(raw.get("account"));
        String orderStatus = text(raw.get("order_status"));
        String rawAsin = text(raw.get("asin"));

        if (account.isEmpty()) {
            throw BizException.badRequest("账号不能为空");
        }
        if (rawAsin.isEmpty()) {
            throw BizException.badRequest("ASIN不能为空");
        }
        if (orderStatus.isEmpty()) {
            throw BizException.badRequest("平台状态不能为空");
        }
        if (account.length() > LIMITS.get("account")) {
            throw BizException.badRequest("账号超过 " + LIMITS.get("account") + " 字符");
        }
        if (orderStatus.length() > LIMITS.get("order_status")) {
            throw BizException.badRequest("平台状态超过 " + LIMITS.get("order_status") + " 字符");
        }

        // ASIN 按逗号拆开，拆几段就生成几条记录
        List<String> asins = splitValues(rawAsin);
        if (asins.isEmpty()) {
            throw BizException.badRequest("ASIN不能为空");
        }
        for (String asin : asins) {
            if (asin.length() > LIMITS.get("asin")) {
                throw BizException.badRequest("ASIN 超过 " + LIMITS.get("asin") + " 字符：" + asin);
            }
        }

        String skuText = text(raw.get("sku_count"));
        if (skuText.isEmpty()) {
            throw BizException.badRequest("sku数量不能为空");
        }
        // sku数量 同样按逗号拆开，与 ASIN 一一对应；段数不足按 1 兜底
        List<Long> skuCounts = splitSkuCounts(skuText, asins.size());

        long packageCount = parseRequiredUnsigned(raw.get("package_count"), "包裹数量");
        LocalDate orderDay = parseOrderDay(raw.get("order_day"), workbook);
        BigDecimal amount = parseAmountOrZero(raw.get("total_amount_cny"));

        // 国家由账号最后一个字母确定（对应基本信息表 country 列）；末位字母无法识别时兜底取文件「国家」列
        String country = countryFromAccount(account, countryByLetter);
        if (country.isEmpty()) {
            country = CountryNames.toChinese(text(raw.get("country")));
        }
        // 无法匹配国家：跳过该行，不导入
        if (country.isEmpty()) {
            return List.of();
        }
        if (country.length() > LIMITS.get("country")) {
            throw BizException.badRequest("国家超过 " + LIMITS.get("country") + " 字符");
        }

        List<Map<String, Object>> result = new ArrayList<>();
        for (int i = 0; i < asins.size(); i++) {
            String asin = asins.get(i);
            Map<String, Object> record = new LinkedHashMap<>();
            record.put("account", account);
            record.put("asin", asin);
            record.put("country", country);
            record.put("asin_country", asin + country);
            record.put("asin_site", asin + account);
            record.put("order_day", orderDay);
            record.put("package_count", packageCount);
            record.put("sku_count", skuCounts.get(i));
            record.put("order_status", orderStatus);
            record.put("total_amount_cny", amount);
            record.put("product_name", null);
            result.add(record);
        }
        return result;
    }

    /**
     * sku数量拆分：按逗号切开后与 ASIN 按下标对应。
     *
     * <p>规则：段数与 ASIN 数一致则一一对应；只有一段则所有 ASIN 共用；
     * 段数不足的补 1；无法解析的数字按 1 处理（不因个别脏值阻断整批导入）。</p>
     */
    private List<Long> splitSkuCounts(String value, int asinCount) {
        List<Long> parsed = new ArrayList<>();
        for (String part : splitValues(value)) {
            parsed.add(parseCountOrOne(part));
        }
        List<Long> result = new ArrayList<>(asinCount);
        for (int i = 0; i < asinCount; i++) {
            if (parsed.isEmpty()) {
                result.add(1L);
            } else if (parsed.size() == 1) {
                result.add(parsed.get(0));
            } else if (i < parsed.size()) {
                result.add(parsed.get(i));
            } else {
                result.add(parsed.get(parsed.size() - 1));
            }
        }
        return result;
    }

    /** 必填非负整数：空值/负数/小数/超范围直接报错。 */
    private long parseRequiredUnsigned(Object cellValue, String fieldName) {
        String value = text(cellValue).replace(",", "");
        if (value.isEmpty()) {
            throw BizException.badRequest(fieldName + "不能为空");
        }
        try {
            BigDecimal number = new BigDecimal(value).stripTrailingZeros();
            if (number.signum() < 0 || number.scale() > 0 || number.compareTo(UINT_MAX) > 0) {
                throw BizException.badRequest(fieldName + "须为 0 ~ " + UINT_MAX + " 的整数：" + value);
            }
            return number.longValue();
        } catch (NumberFormatException ex) {
            throw BizException.badRequest(fieldName + "须为整数：" + value);
        }
    }

    private Long parseCountOrOne(String value) {
        String trimmed = value == null ? "" : value.trim().replace(",", "");
        if (trimmed.isEmpty()) {
            return 1L;
        }
        try {
            BigDecimal number = new BigDecimal(trimmed).stripTrailingZeros();
            if (number.signum() < 0 || number.scale() > 0 || number.compareTo(UINT_MAX) > 0) {
                return 1L;
            }
            return number.longValue();
        } catch (NumberFormatException ex) {
            return 1L;
        }
    }

    /** 拆分「A,B」「A，B」这类多值单元格，保留原有顺序与重复项。 */
    private List<String> splitValues(String value) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty()) {
            return List.of();
        }
        List<String> parts = new ArrayList<>();
        for (String part : trimmed.split("[,，;；]")) {
            String item = part.trim();
            if (!item.isEmpty()) {
                parts.add(item);
            }
        }
        return parts;
    }

    /** 解析金额；空值和 null 占位按 0 处理，不阻断整批导入。 */
    private BigDecimal parseAmountOrZero(Object cellValue) {
        BigDecimal number = cellValue instanceof Cell cell ? ExcelSupport.cellDecimal(cell) : null;
        if (number == null) {
            return new BigDecimal("0.00");
        }
        BigDecimal normalized = number.stripTrailingZeros();
        if (normalized.abs().compareTo(AMOUNT_LIMIT) >= 0 || normalized.scale() > 2) {
            throw BizException.badRequest("产品总金额(元) 须在字段范围内且最多两位小数");
        }
        return normalized.setScale(2, RoundingMode.UNNECESSARY);
    }

    /** 解析下单日期，只保留日期部分（丢弃时分秒）。 */
    private LocalDate parseOrderDay(Object cellValue, Workbook workbook) {
        if (!(cellValue instanceof Cell cell)) {
            throw BizException.badRequest("下单时间无效");
        }
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            type = cell.getCachedFormulaResultType();
        }
        if (type == CellType.NUMERIC) {
            double number;
            try {
                number = cell.getNumericCellValue();
            } catch (IllegalStateException ex) {
                number = -1;
            }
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
        if (text == null || text.trim().isEmpty() || "null".equalsIgnoreCase(text.trim())) {
            throw BizException.badRequest("下单时间无效");
        }
        // 去掉时分秒：取前 10 位日期部分，兼容 "2026-12-22 23:28:29" 与 "2026/12/22 23:28:29"
        String normalized = text.trim().replace('/', '-');
        if (normalized.length() > 10) {
            normalized = normalized.substring(0, 10).trim();
        }
        LocalDate date;
        try {
            date = LocalDate.parse(normalized);
        } catch (DateTimeParseException ex) {
            throw BizException.badRequest("下单时间无效：" + text.trim());
        }
        if (date.getYear() < 1000) {
            throw BizException.badRequest("下单时间超出数据库日期范围");
        }
        return date;
    }

    /** 按账号最后一个字母匹配基本信息表里的中文国家名。 */
    private String countryFromAccount(String account, Map<String, String> countryByLetter) {
        if (account.isEmpty() || countryByLetter == null || countryByLetter.isEmpty()) {
            return "";
        }
        char last = Character.toUpperCase(account.charAt(account.length() - 1));
        if (!Character.isLetter(last)) {
            return "";
        }
        return countryByLetter.getOrDefault(String.valueOf(last), "");
    }

    private String headerKey(String value) {
        return text(value).replaceAll("\\s+", "").toLowerCase()
                .replace('＋', '+').replace('（', '(').replace('）', ')');
    }

    private String text(Object value) {
        if (value instanceof Cell cell) {
            String text = ExcelSupport.cellText(cell);
            return text == null ? "" : text.trim();
        }
        return value == null ? "" : String.valueOf(value).trim();
    }
}
