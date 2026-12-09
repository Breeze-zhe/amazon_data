package com.amazondata.common;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Excel 读取辅助：表头归一化、单元格取值、日期解析。
 * 归一化规则与旧系统一致（去空格/下划线/标点后再比较表头）。
 */
public final class ExcelSupport {

    private static final DateTimeFormatter[] DATE_FORMATS = {
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("yyyy/M/d"),
            DateTimeFormatter.ofPattern("yyyy.M.d"),
            DateTimeFormatter.ofPattern("yyyyMMdd"),
            DateTimeFormatter.ofPattern("yyyy-M-d")
    };

    private ExcelSupport() {
    }

    /** 打开工作簿（同时兼容 .xlsx / .xls）。 */
    public static Workbook open(InputStream stream) {
        try {
            return WorkbookFactory.create(stream);
        } catch (IOException | RuntimeException ex) {
            throw new BizException(400, "无法读取 Excel 文件，请检查文件格式和内容");
        }
    }

    public static Workbook open(java.io.File file) {
        try {
            return WorkbookFactory.create(file, null, true);
        } catch (IOException | RuntimeException ex) {
            throw new BizException(400, "无法读取 Excel 文件，请检查文件格式和内容");
        }
    }

    /** 首行表头文本（已 trim，空列保留空串）。 */
    public static List<String> readHeaders(Sheet sheet) {
        Row row = sheet.getRow(sheet.getFirstRowNum());
        List<String> headers = new ArrayList<>();
        if (row == null) {
            return headers;
        }
        int lastCell = Math.max(row.getLastCellNum(), 0);
        for (int index = 0; index < lastCell; index++) {
            Cell cell = row.getCell(index);
            String text = cellText(cell);
            headers.add(text == null ? "" : text);
        }
        return headers;
    }

    /** 表头归一化：去掉空白、下划线与常见中英文标点。 */
    public static String normalizeHeader(String header) {
        if (header == null) {
            return "";
        }
        return header.trim().toLowerCase()
                .replaceAll("[\\s_\\-./\\\\:：,，;；()（）\\[\\]【】]+", "");
    }

    /** 构建归一化表头到原始表头的索引，重复表头以首个为准。 */
    public static Map<String, String> headerIndex(List<String> headers) {
        Map<String, String> index = new LinkedHashMap<>();
        for (String header : headers) {
            String key = normalizeHeader(header);
            if (!key.isEmpty() && !index.containsKey(key)) {
                index.put(key, header);
            }
        }
        return index;
    }

    /** 单元格文本；空白单元格返回 null。 */
    public static String cellText(Cell cell) {
        if (cell == null) {
            return null;
        }
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            type = cell.getCachedFormulaResultType();
        }
        switch (type) {
            case STRING -> {
                String text = cell.getStringCellValue().trim();
                return text.isEmpty() ? null : text;
            }
            case NUMERIC -> {
                double number = cell.getNumericCellValue();
                if (DateUtil.isCellDateFormatted(cell)) {
                    LocalDateTime dateTime = DateUtil.getLocalDateTime(cell.getNumericCellValue());
                    return dateTime.toLocalDate().toString();
                }
                if (number == Math.floor(number) && !Double.isInfinite(number)) {
                    long integral = (long) number;
                    return String.valueOf(integral);
                }
                return BigDecimal.valueOf(number).stripTrailingZeros().toPlainString();
            }
            case BOOLEAN -> {
                return String.valueOf(cell.getBooleanCellValue());
            }
            default -> {
                return null;
            }
        }
    }

    /** 单元格日期；无法解析返回 null。 */
    public static LocalDate cellDate(Cell cell, Workbook workbook) {
        if (cell == null) {
            return null;
        }
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            type = cell.getCachedFormulaResultType();
        }
        if (type == CellType.NUMERIC) {
            if (DateUtil.isCellDateFormatted(cell)) {
                return DateUtil.getLocalDateTime(cell.getNumericCellValue()).toLocalDate();
            }
            double number = cell.getNumericCellValue();
            if (number >= 1) {
                return DateUtil.getLocalDateTime(number).toLocalDate();
            }
            return null;
        }
        if (type == CellType.STRING) {
            return parseDate(cell.getStringCellValue());
        }
        return null;
    }

    /** 解析多种日期写法。 */
    public static LocalDate parseDate(String text) {
        if (text == null) {
            return null;
        }
        String normalized = text.trim();
        if (normalized.isEmpty()) {
            return null;
        }
        String candidate = normalized.length() > 10 ? normalized.substring(0, 10) : normalized;
        for (DateTimeFormatter formatter : DATE_FORMATS) {
            try {
                return LocalDate.parse(candidate, formatter);
            } catch (DateTimeParseException ignored) {
                // 尝试下一种写法
            }
        }
        try {
            return LocalDate.parse(normalized.replace('/', '-'));
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    /** 数值单元格；非数值返回 null。 */
    public static BigDecimal cellDecimal(Cell cell) {
        if (cell == null) {
            return null;
        }
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            type = cell.getCachedFormulaResultType();
        }
        if (type == CellType.NUMERIC) {
            return BigDecimal.valueOf(cell.getNumericCellValue());
        }
        if (type == CellType.STRING) {
            return RowValues.decimal(cell.getStringCellValue().replace(",", ""));
        }
        return null;
    }

    /** 行是否整行为空。 */
    public static boolean isEmptyRow(Row row) {
        if (row == null) {
            return true;
        }
        for (int index = row.getFirstCellNum(); index < row.getLastCellNum(); index++) {
            if (cellText(row.getCell(index)) != null) {
                return false;
            }
        }
        return true;
    }
}