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
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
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

    /** 「简称」列：既是账号简称，末位字符又是国家代码。 */
    private static final String SITE_SOURCE_HEADER = COUNTRY_SOURCE_HEADER;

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
        EXPLICIT_HEADER_TO_COLUMN.put("价格", "price");
        EXPLICIT_HEADER_TO_COLUMN.put("售价", "price");
        EXPLICIT_HEADER_TO_COLUMN.put("单价", "price");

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
        COLUMN_ALIASES.put("price", List.of("价格", "售价", "单价", "Price"));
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
            // 全量同步：Excel 中消失的记录标记淘汰
            return synchronizeWorkbook(workbook, true, "连接信息刷新完成");
        } catch (BizException ex) {
            throw ex;
        } catch (java.io.IOException ex) {
            throw BizException.serverError("读取 Excel 失败：" + ex.getMessage());
        }
    }

    /**
     * 上传导入：按 ASIN + 国家做新增或更新，不影响文件里没出现的既有记录
     * （避免只传几条新链接就把其余产品全部标记淘汰）。
     */
    @Transactional(rollbackFor = Exception.class)
    public RefreshResult importFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw BizException.badRequest("请选择要导入的 Excel 文件");
        }
        try (Workbook workbook = ExcelSupport.open(file.getInputStream())) {
            return synchronizeWorkbook(workbook, false, "链接信息导入完成");
        } catch (BizException ex) {
            throw ex;
        } catch (java.io.IOException ex) {
            throw BizException.serverError("读取上传文件失败：" + ex.getMessage());
        }
    }

    private RefreshResult synchronizeWorkbook(Workbook workbook, boolean obsoleteMissing, String message) {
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
            String site = ExcelSupport.cellText(row.getCell(countryColumn));
            String country = lastCharacter(site);
            if (asin == null || asin.isBlank() || country == null) {
                skippedMissingKey++;
                continue;
            }
            String normalizedSite = site == null ? "" : site.trim();
            // site 取「简称」列原值（账号简称）；seller_sku_site = seller_sku + site
            String sellerSku = RowValues.text(
                    mapping.containsKey("seller_sku") ? ExcelSupport.cellText(row.getCell(mapping.get("seller_sku"))) : null);
            String skuSite = normalizedSite.isEmpty() || sellerSku.isEmpty()
                    ? "" : sellerSku + normalizedSite;
            // 去重键用 asin + seller_sku_site（同一 SKU 在多账号下各有独立记录），
            // 拼不出时退回 asin + country，兼容历史数据。
            String key = buildKey(asin.trim(), skuSite, country);
            if (candidates.containsKey(key)) {
                skippedDuplicate++;
                continue;
            }
            Map<String, Object> candidate = buildCandidate(row, mapping, asin.trim(), country);
            applySite(candidate, normalizedSite, skuSite);
            candidates.put(key, candidate);
        }

        if (candidates.isEmpty()) {
            throw BizException.badRequest("源 Excel 中没有有效的 ASIN + 国家记录，数据库未做修改");
        }

        Map<String, Map<String, Object>> existingRows = loadExistingRows();
        List<Map<String, Object>> inserts = new ArrayList<>();
        int matchedExisting = 0;
        int updatedRows = 0;
        int reactivatedRows = 0;
        // 记录本次已匹配到的已有行 id，用于淘汰判断（不能按 key 判断：
        // 同一行登记了多个键，只有其中一个与候选一致，其余会被误判为「Excel 中已消失」）
        Set<String> matchedIds = new HashSet<>();

        for (Map.Entry<String, Map<String, Object>> entry : candidates.entrySet()) {
            Map<String, Object> candidate = entry.getValue();
            Map<String, Object> existing = findExisting(existingRows, entry.getKey(), candidate);
            if (existing == null) {
                inserts.add(candidate);
                continue;
            }
            matchedExisting++;
            String existingId = RowValues.text(existing.get("id"));
            if (!existingId.isEmpty()) {
                matchedIds.add(existingId);
            }
            ExistingUpdate update = buildExistingUpdate(candidate, existing);
            if (update.fieldsChanged()) {
                updatedRows++;
            }
            if (update.reactivated()) {
                reactivatedRows++;
            }
            if (!update.updates().isEmpty()) {
                updateBySkuSiteOrCountry(candidate, existing, update.updates());
            }
        }

        LocalDate syncDay = LocalDate.now();
        int obsoletedRows = 0;
        // 同一个数据库行可能被登记成多个键，先去重再判断，避免重复处理
        Set<String> handledIds = new HashSet<>();
        for (Map.Entry<String, Map<String, Object>> entry : existingRows.entrySet()) {
            Map<String, Object> existing = entry.getValue();
            String existingId = RowValues.text(existing.get("id"));
            if (!existingId.isEmpty() && !handledIds.add(existingId)) {
                continue;
            }
            if (!obsoleteMissing) {
                continue;
            }
            // 本次 Excel 里已匹配到的行，不淘汰
            if (!existingId.isEmpty() && matchedIds.contains(existingId)) {
                continue;
            }
            if (existingId.isEmpty() && candidates.containsKey(entry.getKey())) {
                continue;
            }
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
                updateByRowId(existingId, existing, updates);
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

        return new RefreshResult(stats, unmappedHeaders(excelHeaders, mapping, countryHeader), message);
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
        if ("price".equals(column)) {
            return normalizePrice(cell);
        }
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

    /**
     * 价格：转成两位小数的数值入库（price 为 DECIMAL(10,2)）。
     *
     * <p>兼容数值单元格与带币种符号/千分位/单位的文本（如「¥29.9」「1,299.00 元」）；
     * 空值或无法解析的文本返回 null，保持库中已有价格不被清空。</p>
     */
    private BigDecimal normalizePrice(Cell cell) {
        BigDecimal decimal = ExcelSupport.cellDecimal(cell);
        if (decimal == null) {
            String text = ExcelSupport.cellText(cell);
            if (text == null) {
                return null;
            }
            String cleaned = text.replaceAll("[¥￥$,\\s元]", "");
            decimal = RowValues.decimal(cleaned);
        }
        return decimal == null ? null : decimal.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * 查找候选行对应的已有记录，按精确度依次回退：
     * asin+seller_sku_site → asin+country → asin+seller_sku。
     */
    private Map<String, Object> findExisting(Map<String, Map<String, Object>> existingRows,
                                             String primaryKey,
                                             Map<String, Object> candidate) {
        Map<String, Object> found = existingRows.get(primaryKey);
        if (found != null) {
            return found;
        }
        String asin = RowValues.text(candidate.get("asin"));
        String country = RowValues.text(candidate.get("country"));
        if (!asin.isEmpty() && !country.isEmpty()) {
            found = existingRows.get(asin + "|" + country);
            if (found != null) {
                return found;
            }
        }
        String sellerSku = RowValues.text(candidate.get("seller_sku"));
        if (!asin.isEmpty() && !sellerSku.isEmpty()) {
            found = existingRows.get(asin + "|sku:" + sellerSku);
        }
        return found;
    }

    /**
     * 加载已有行，建立多套键索引，确保「老数据（seller_sku_site 为空）」和
     * 「新数据（有 seller_sku_site）」都能被同一份 Excel 正确匹配，不会重复插入。
     *
     * <p>三重键：
     * <ol>
     *   <li>asin|seller_sku_site —— 新结构首选，同 ASIN 多账号各自唯一</li>
     *   <li>asin|country —— 老数据（无 site）的兜底</li>
     *   <li>asin|seller_sku —— 最后兜底，防止 site 缺失但 sku 一致时重复</li>
     * </ol>
     * key 相同时以先注册的为准，避免同一行被多次登记。</p>
     */
    private Map<String, Map<String, Object>> loadExistingRows() {
        Map<String, Map<String, Object>> existing = new LinkedHashMap<>();
        for (Map<String, Object> row : mapper.selectAll()) {
            String asin = RowValues.text(row.get("asin"));
            String country = RowValues.text(row.get("country"));
            if (asin.isEmpty() || country.isEmpty()) {
                continue;
            }
            String skuSite = RowValues.text(row.get("seller_sku_site"));
            String sellerSku = RowValues.text(row.get("seller_sku"));

            if (!skuSite.isEmpty()) {
                existing.putIfAbsent(asin + "|" + skuSite, row);
            }
            // 老数据兜底：按 asin+country 登记，供无法拼出 seller_sku_site 的候选匹配
            existing.putIfAbsent(asin + "|" + country, row);
            // 最后兜底：按 asin+seller_sku 登记
            if (!sellerSku.isEmpty()) {
                existing.putIfAbsent(asin + "|sku:" + sellerSku, row);
            }
        }
        return existing;
    }

    /**
     * 去重键：优先 asin + seller_sku_site（同一 SKU 多账号各算一条），
     * 无法拼出 seller_sku_site 时退回 asin + country，兼容历史数据。
     */
    private String buildKey(String asin, String skuSite, String country) {
        return skuSite.isEmpty() ? asin + "|" + country : asin + "|" + skuSite;
    }

    /**
     * 写入 site、seller_sku_site、asin_site。
     *
     * <p>site 取 Excel「简称」列原值（账号简称，如 UQM/LCU）；
     * seller_sku_site = seller_sku + site，asin_site = asin + site，
     * 与备货表的拼接口径一致（无分隔符）。</p>
     */
    private void applySite(Map<String, Object> candidate, String site, String skuSite) {
        if (site.isEmpty()) {
            return;
        }
        candidate.put("site", site);
        if (!skuSite.isEmpty()) {
            candidate.put("seller_sku_site", skuSite);
        }
        String asin = RowValues.text(candidate.get("asin"));
        if (!asin.isEmpty()) {
            candidate.put("asin_site", asin + site);
        }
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
        // 数值列按数值比较，避免 29.9 与 29.90 被判定为不同而重复更新
        BigDecimal leftDecimal = RowValues.decimal(RowValues.text(current));
        BigDecimal rightDecimal = RowValues.decimal(RowValues.text(candidate));
        if (leftDecimal != null && rightDecimal != null) {
            return leftDecimal.compareTo(rightDecimal) == 0;
        }
        String left = RowValues.text(current);
        String right = RowValues.text(candidate);
        return left.equals(right);
    }

    private void updateByKey(String asin, String country, Map<String, Object> updates) {
        DynamicSql.update(jdbcTemplate, TABLE, "`asin` = ? AND `country` = ?",
                List.of(asin, country), updates);
    }

    /**
     * 按主键 id 更新单行，最精确。
     *
     * <p>淘汰标记必须按 id 定位：同 asin + country 可能存在多个账号行，
     * 按 (asin, country) 更新会把它们一起改掉。</p>
     */
    private void updateByRowId(String id, Map<String, Object> existing, Map<String, Object> updates) {
        if (!id.isEmpty()) {
            DynamicSql.update(jdbcTemplate, TABLE, "`id` = ?", List.of(id), updates);
            return;
        }
        updateByKey(RowValues.text(existing.get("asin")), RowValues.text(existing.get("country")), updates);
    }

    /**
     * 优先按 asin + seller_sku_site 精确更新；老数据没有 seller_sku_site 时退回 asin + country。
     */
    private void updateBySkuSiteOrCountry(Map<String, Object> candidate, Map<String, Object> existing,
                                          Map<String, Object> updates) {
        String asin = RowValues.text(candidate.get("asin"));
        String skuSite = RowValues.text(candidate.get("seller_sku_site"));
        String existingSkuSite = RowValues.text(existing.get("seller_sku_site"));
        if (!skuSite.isEmpty() && !existingSkuSite.isEmpty()) {
            updateBySkuSite(asin, existingSkuSite, updates);
            return;
        }
        updateByKey(asin, RowValues.text(candidate.get("country")), updates);
    }

    /**
     * 按 asin + seller_sku_site 更新单条记录。
     *
     * <p>同一 ASIN 在同一国家下可能存在多个账号（如 GM-PZG-YYG 的 YYF/YYG/YYI/YYS），
     * 只用 asin + country 会一次性改掉多行，必须带上 seller_sku_site 才能精确落到那一行。</p>
     */
    private void updateBySkuSite(String asin, String skuSite, Map<String, Object> updates) {
        DynamicSql.update(jdbcTemplate, TABLE, "`asin` = ? AND `seller_sku_site` = ?",
                List.of(asin, skuSite), updates);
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