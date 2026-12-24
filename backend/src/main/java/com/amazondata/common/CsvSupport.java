package com.amazondata.common;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 简易 CSV 读取器（不依赖第三方库）。
 *
 * <p>兼容 Excel 导出的 CSV：
 * <ul>
 *   <li>编码：带 BOM 的 UTF-8、无 BOM 的 UTF-8、GB18030（GBK）自动识别；</li>
 *   <li>格式：双引号包裹字段、引号内的逗号与换行、"" 表示一个双引号；</li>
 *   <li>换行：CRLF / LF 均可。</li>
 * </ul>
 */
public final class CsvSupport {

    /** 解析结果：首行为表头，其余为数据行。 */
    public record CsvTable(List<String> headers, List<List<String>> rows) {
    }

    private CsvSupport() {
    }

    /** 字节流解码为文本：优先 UTF-8，非法字节序列回退 GB18030。 */
    public static String decode(byte[] bytes) {
        int offset = 0;
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xEF
                && (bytes[1] & 0xFF) == 0xBB
                && (bytes[2] & 0xFF) == 0xBF) {
            offset = 3;
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes, offset, bytes.length - offset))
                    .toString();
        } catch (CharacterCodingException ex) {
            return new String(bytes, offset, bytes.length - offset, Charset.forName("GB18030"));
        }
    }

    /** 读取 CSV：跳过全空行，首个非空行为表头。 */
    public static CsvTable read(byte[] bytes) {
        String text = decode(bytes);
        List<List<String>> records = parse(text);

        List<String> headers = null;
        List<List<String>> rows = new ArrayList<>();
        for (List<String> record : records) {
            if (isBlankRecord(record)) {
                continue;
            }
            if (headers == null) {
                headers = new ArrayList<>(record.size());
                for (String value : record) {
                    headers.add(value == null ? "" : value.trim());
                }
                continue;
            }
            rows.add(record);
        }
        return new CsvTable(headers == null ? List.of() : headers, rows);
    }

    private static boolean isBlankRecord(List<String> record) {
        for (String value : record) {
            if (value != null && !value.trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** 按 RFC 4180 风格逐字符解析。 */
    private static List<List<String>> parse(String text) {
        List<List<String>> records = new ArrayList<>();
        List<String> current = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        int length = text.length();

        for (int index = 0; index < length; index++) {
            char ch = text.charAt(index);
            if (inQuotes) {
                if (ch == '"') {
                    if (index + 1 < length && text.charAt(index + 1) == '"') {
                        field.append('"');
                        index++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    field.append(ch);
                }
                continue;
            }
            if (ch == '"') {
                inQuotes = true;
            } else if (ch == ',') {
                current.add(field.toString());
                field.setLength(0);
            } else if (ch == '\r' || ch == '\n') {
                if (ch == '\r' && index + 1 < length && text.charAt(index + 1) == '\n') {
                    index++;
                }
                current.add(field.toString());
                field.setLength(0);
                records.add(current);
                current = new ArrayList<>();
            } else {
                field.append(ch);
            }
        }
        if (field.length() > 0 || !current.isEmpty()) {
            current.add(field.toString());
            records.add(current);
        }
        return records;
    }
}
