package com.amazondata.basic.importer;

import com.amazondata.basic.dto.RefreshResult;
import com.amazondata.basic.mapper.BasicInfoMapper;
import com.amazondata.basic.support.ProductLinks;
import com.amazondata.common.BizException;
import com.amazondata.common.DynamicSql;
import com.amazondata.common.ExcelSupport;
import com.amazondata.common.RowValues;
import com.amazondata.config.AmazonProperties;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 基本信息 Excel 同步：把「运营链接-模板（全）.xlsx」首表同步进 amazon_data。
 *
 * <p>同步规则（沿用旧系统）：</p>
 * <ol>
 *   <li>以 ASIN + 国家简称 为唯一键，表内重复只保留首行；</li>
 *   <li>新键插入，已有键仅覆盖 Excel 提供的字段；</li>
 *   <li>Excel 中消失的旧记录标记为淘汰（status=0 + obsolete_date）；</li>
 *   <li>被淘汰又重新出现的记录恢复为 status=1 并清空 obsolete_date。</li>
 * </ol>
 */
@Service
public class ProductExcelSynchronizer {

    private static final String TABLE = "amazon_data";
    private static final String COUNTRY_SOURCE_HEADER = "简称";
    private static final int DEFAULT_STATUS = 1;

    /** Excel 表头 → 数据库列（显式映射，优先级最高） */
    private static final Map<String, String> EXPLICIT_HEADER_TO_COLUMN = new LinkedHashMap<>();

    /** 数据库列 → 可接受的表头别名 */
    private static final Map<String, List<String>> COLUMN_ALIASES = new LinkedHashMap<>();

    /** Excel 文本列：不参与日期转换 */
    private static final Set<String> SOURCE_TEXT_COLUMNS = Set.of(
            "title", "point", "senior_a", "deal", "deal_date", "deal_end_date", "stock_remark");

    private static final Set<String> KEY_COLUMNS = Set.of("asin", "country");
    private static final Set<String> LIFECYCLE_COLUMNS = Set.of("id", "status", "obsolete_date");

    static {
        EXPLICIT_HEADER_TO_COLUMN.put("ASIN", "asin");
        EXPLICIT_HEADER_TO_COLUMN.put("seller_sku", "seller_sku");
        EXPLICIT_HEADER_TO_COLUMN.put("销售建议", "remark");
        EXPLICIT_HEADER_TO_COLUMN.put("国家", "country_name");
        EXPLICIT_HEADER_TO_COLUMN.put("产品", "name");
        EXPLICIT_HEADER_TO_COLUMN.put("运营", "operation");
        EXPLICIT_HEADER_TO_COLUMN.put("小组", "group");
        EXPLICIT_HEADER_TO_COLUMN.put("接手月份", "select_date");
        EXPLICIT_HEADER_TO_COLUMN.put("ASIN+国家", "asin_country");
        EXPLICIT_HEADER_TO_COLUMN.put("标题", "title");
        EXPLICIT_HEADER_TO_COLUMN.put("五点", "point");
        EXPLICIT_HEADER_TO_COLUMN.put("A+", "senior_a");
        EXPLICIT_HEADER_TO_COLUMN.put("活动", "deal");
        EXPLICIT_HEADER_TO_COLUMN.put("活动开始时间", "deal_date");
        EXPLICIT_HEADER_TO_COLUMN.put("活动开始日期", "deal_date");
        EXPLICIT_HEADER_TO_COLUMN.put("活动结束时间", "deal_end_date");
        EXPLICIT_HEADER_TO_COLUMN.put("活动结束日期", "deal_end_date");
        EXPLICIT_HEADER_TO_COLUMN.put("库存备注", "stock_remark");
        EXPLICIT_HEADER_TO_COLUMN.put("图床", "picture");
        EXPLICIT_HEADER_TO_COLUMN.put("图床链接", "picture");
        EXPLICIT_HEADER_TO_COLUMN.put("图片", "picture");
        EXPLICIT_HEADER_TO_COLUMN.put("图片链接", "picture");
        EXPLICIT_HEADER_TO_COLUMN.put("pickture", "picture");
        EXPLICIT_HEADER_TO_COLUMN.put("picture", "picture");

        COLUMN_ALIASES.put("asin", List.of("ASIN"));
        COLUMN_ALIASES.put("country_name", List.of("国家"));
        COLUMN_ALIASES.put("remark", List.of("销售建议"));
        COLUMN_ALIASES.put("title", List.of("标题"));
        COLUMN_ALIASES.put("name", List.of("产品"));
        COLUMN_ALIASES.put("seller_sku", List.of("seller_sku"));
        COLUMN_ALIASES.put("point", List.of("五点"));
        COLUMN_ALIASES.put("senior_a", List.of("A+"));
        COLUMN_ALIASES.put("group", List.of("小组"));
        COLUMN_ALIASES.put("select_date", List.of("接手月份"));
        COLUMN_ALIASES.put("obsolete_date", List.of("淘汰月份"));
        COLUMN_ALIASES.put("status", List.of("状态"));
        COLUMN_ALIASES.put("deal", List.of("活动"));
        COLUMN_ALIASES.put("deal_date", List.of("活动开始时间"));
        COLUMN_ALIASES.put("asin_country", List.of("ASIN+国家"));
    }

    private final BasicInfoMapper mapper;
    private final AmazonProperties properties;
    private final JdbcTemplate jdbcTemplate;

    public ProductExcelSynchronizer(BasicInfoMapper mapper, AmazonProperties properties,
                                    JdbcTemplate jdbcTemplate) {
        this.mapper = mapper;
        this.properties = properties;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(rollbackFor = Exception.class)
    public RefreshResult synchronize() {
        String excelPath = properties.excelPath();
        File file = excelPath == null ? null : new File(excelPath);
        if (file == null || !file.exists()) {
            throw BizException.badRequest("Excel 文件不存在：" + excelPath);
        }
        try (Workbook workbook = ExcelSupport.open(file)) {
            return synchronize(workbook);
        } catch (BizException ex) {
            throw ex;
        } catch (java.io.IOException ex) {
            throw BizException.serverError("读取 Excel 失败：" + ex.getMessage());
        }
    }

    private RefreshResult synchronize(Workbook workbook) {
        Sheet sheet = workbook.getSheetAt(0);
        List<String> excelHeaders = ExcelSupport.readHeaders(sheet);
        Map<String, String> headerIndex = ExcelSupport.headerIndex(excelHeaders);

        List<String> databaseColumns = insertableColumns();
        Map<String, Integer> mapping = buildMapping(excelHeaders, headerIndex, databaseColumns);

        if (!mapping.containsKey("asin")) {
            throw BizException.badRequest("源 Excel 缺少必需表头：ASIN");
        }
        if (!headerIndex.containsKey(ExcelSupport.normalizeHeader(COUNTRY_SOURCE_HEADER))) {
            throw BizException.badRequest("源 Excel 缺少必需表头：" + COUNTRY_SOURCE_HEADER);
        }

        String countryHeader = headerIndex.get(ExcelSupport.normalizeHeader(COUNTRY_SOURCE_HEADER));
        int countryColumn = excelHeaders.indexOf(countryHeader);
        int asinColumn = mapping.get("asin");

        Map<String, Map<String, Object>> candidates = new LinkedHashMap<>();
        int totalRows = 0;
        int skippedMissingKey = 0;
        int skippedDuplicate = 0;

        for (int rowIndex = sheet.getFirstRowNum() + 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
            Row row = sheet.getRow(rowIndex);
            if (ExcelSupport.isEmptyRow(row)) {
                continue;
            }
            totalRows++;
            String asin = ExcelSupport.cellText(row.getCell(asinColumn));
            String country = lastCharacter(ExcelSupport.cellText(row.getCell(countryColumn)));
            if (asin == null || asin.isBlank() || country == null) {
                skippedMissingKey++;
                continue;
            }
            String key = asin.trim() + "|" + country;
            if (candidates.containsKey(key)) {
                skippedDuplicate++;
                continue;
            }
            candidates.put(key, buildCandidate(row, mapping, asin.trim(), country));
        }

        if (candidates.isEmpty()) {
            throw BizException.badRequest("源 Excel 中没有有效的 ASIN + 国家记录，数据库未做修改");
        }

        Map<String, Map<String, Object>> existingRows = loadExistingRows();
        List<Map<String, Object>> inserts = new ArrayList<>();
        int matchedExisting = 0;
        int updatedRows = 0;
        int reactivatedRows = 0;

        for (Map.Entry<String, Map<String, Object>> entry : candidates.entrySet()) {
            Map<String, Object> existing = existingRows.get(entry.getKey());
            if (existing == null) {
                inserts.add(entry.getValue());
                continue;
            }
            matchedExisting++;
            ExistingUpdate update = buildExistingUpdate(entry.getValue(), existing);
            if (update.fieldsChanged()) {
                updatedRows++;
            }
            if (update.reactivated()) {
                reactivatedRows++;
            }
            if (!update.updates().isEmpty()) {
                updateByKey(entry.getValue().get("asin").toString(),
                        entry.getValue().get("country").toString(), update.updates());
            }
        }

        LocalDate syncDay = LocalDate.now();
        int obsoletedRows = 0;
        for (Map.Entry<String, Map<String, Object>> entry : existingRows.entrySet()) {
            if (candidates.containsKey(entry.getKey())) {
                continue;
            }
            Map<String, Object> existing = entry.getValue();
            Map<String, Object> updates = new LinkedHashMap<>();
            String status = RowValues.text(existing.get("status"));
            if (!"0".equals(status)) {
                updates.put("status", 0);
                updates.put("obsolete_date", syncDay);
                obsoletedRows++;
            } else if (RowValues.blank(existing.get("obsolete_date"))) {
                updates.put("obsolete_date", syncDay);
            }
            if (!updates.isEmpty()) {
                updateByKey(RowValues.text(existing.get("asin")),
                        RowValues.text(existing.get("country")), updates);
            }
        }

        int inserted = 0;
        for (Map<String, Object> insert : inserts) {
            DynamicSql.insertRows(jdbcTemplate, TABLE, List.of(insert));
            inserted++;
        }

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("total_rows", totalRows);
        stats.put("inserted_rows", inserted);
        stats.put("updated_existing_rows", updatedRows);
        stats.put("obsoleted_rows", obsoletedRows);
        stats.put("reactivated_rows", reactivatedRows);
        stats.put("matched_existing", matchedExisting);
        stats.put("skipped_duplicate_in_file", skippedDuplicate);
        stats.put("skipped_missing_key", skippedMissingKey);

        return new RefreshResult(stats, unmappedHeaders(excelHeaders, mapping, countryHeader), "连接信息刷新完成");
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
        List<String> missing = new ArrayList<>();
        for (String required : List.of("asin", "country", "status", "obsolete_date")) {
            if (!names.contains(required)) {
                missing.add(required);
            }
        }
        if (!missing.isEmpty()) {
            throw BizException.serverError("目标表缺少必需字段：" + String.join(", ", missing));
        }
        return names;
    }

    private Map<String, Integer> buildMapping(List<String> excelHeaders,
                                              Map<String, String> headerIndex,
                                              List<String> databaseColumns) {
        Map<String, Integer> mapping = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : EXPLICIT_HEADER_TO_COLUMN.entrySet()) {
            String column = entry.getValue();
            String header = headerIndex.get(ExcelSupport.normalizeHeader(entry.getKey()));
            if (databaseColumns.contains(column) && header != null) {
                mapping.put(column, excelHeaders.indexOf(header));
            }
        }
        for (String column : databaseColumns) {
            if (mapping.containsKey(column) || "country".equals(column)) {
                continue;
            }
            Integer index = findHeaderIndex(column, headerIndex, excelHeaders);
            if (index != null) {
                mapping.put(column, index);
            }
        }
        return mapping;
    }

    private Integer findHeaderIndex(String column, Map<String, String> headerIndex, List<String> excelHeaders) {
        String direct = headerIndex.get(ExcelSupport.normalizeHeader(column));
        if (direct != null) {
            return excelHeaders.indexOf(direct);
        }
        for (String alias : COLUMN_ALIASES.getOrDefault(column, List.of())) {
            String header = headerIndex.get(ExcelSupport.normalizeHeader(alias));
            if (header != null) {
                return excelHeaders.indexOf(header);
            }
        }
        return null;
    }

    private List<String> unmappedHeaders(List<String> excelHeaders,
                                         Map<String, Integer> mapping,
                                         String countryHeader) {
        Set<Integer> used = new LinkedHashSet<>(mapping.values());
        List<String> unmapped = new ArrayList<>();
        String countryKey = ExcelSupport.normalizeHeader(COUNTRY_SOURCE_HEADER);
        for (int index = 0; index < excelHeaders.size(); index++) {
            String header = excelHeaders.get(index);
            if (used.contains(index) || header.equals(countryHeader)) {
                continue;
            }
            if (ExcelSupport.normalizeHeader(header).equals(countryKey)) {
                continue;
            }
            unmapped.add(header);
        }
        return unmapped;
    }

    private Map<String, Object> buildCandidate(Row row, Map<String, Integer> mapping, String asin, String country) {
        Map<String, Object> dbRow = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : mapping.entrySet()) {
            String column = entry.getKey();
            if (LIFECYCLE_COLUMNS.contains(column)) {
                continue;
            }
            Object value = normalizeValue(column, row.getCell(entry.getValue()));
            if (value != null) {
                dbRow.put(column, value);
            }
        }
        dbRow.put("asin", asin);
        dbRow.put("country", country);
        dbRow.put("status", DEFAULT_STATUS);
        dbRow.put("link", ProductLinks.buildProductLink(country, asin));
        return dbRow;
    }

    private Object normalizeValue(String column, Cell cell) {
        String text = ExcelSupport.cellText(cell);
        if (text == null) {
            return null;
        }
        if (SOURCE_TEXT_COLUMNS.contains(column)) {
            return text;
        }
        if (column.endsWith("_date") || "select_date".equals(column)) {
            LocalDate date = ExcelSupport.cellDate(cell, cell.getSheet().getWorkbook());
            return date == null ? text : date;
        }
        return text;
    }

    private Map<String, Map<String, Object>> loadExistingRows() {
        Map<String, Map<String, Object>> existing = new LinkedHashMap<>();
        for (Map<String, Object> row : mapper.selectAll()) {
            String asin = RowValues.text(row.get("asin"));
            String country = RowValues.text(row.get("country"));
            if (asin.isEmpty() || country.isEmpty()) {
                continue;
            }
            existing.putIfAbsent(asin + "|" + country, row);
        }
        return existing;
    }

    private ExistingUpdate buildExistingUpdate(Map<String, Object> candidate, Map<String, Object> existing) {
        Map<String, Object> updates = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : candidate.entrySet()) {
            String column = entry.getKey();
            Object value = entry.getValue();
            if (KEY_COLUMNS.contains(column) || LIFECYCLE_COLUMNS.contains(column)) {
                continue;
            }
            if (value == null || "".equals(value)) {
                continue;
            }
            if (!sameValue(existing.get(column), value)) {
                updates.put(column, value);
            }
        }
        boolean fieldsChanged = !updates.isEmpty();
        String status = RowValues.text(existing.get("status"));
        boolean reactivated = "0".equals(status);
        if (!"1".equals(status)) {
            updates.put("status", DEFAULT_STATUS);
        }
        if (!RowValues.blank(existing.get("obsolete_date"))) {
            updates.put("obsolete_date", null);
        }
        return new ExistingUpdate(updates, fieldsChanged, reactivated);
    }

    private boolean sameValue(Object current, Object candidate) {
        String left = RowValues.text(current);
        String right = RowValues.text(candidate);
        return left.equals(right);
    }

    private void updateByKey(String asin, String country, Map<String, Object> updates) {
        DynamicSql.update(jdbcTemplate, TABLE, "`asin` = ? AND `country` = ?",
                List.of(asin, country), updates);
    }

    private String lastCharacter(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.substring(trimmed.length() - 1);
    }

    private record ExistingUpdate(Map<String, Object> updates, boolean fieldsChanged, boolean reactivated) {
    }
}