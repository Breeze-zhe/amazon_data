package com.amazondata.daydata.service.impl;

import com.amazondata.auth.CurrentUser;
import com.amazondata.common.BizException;
import com.amazondata.common.RowValues;
import com.amazondata.daydata.dto.DayDataPage;
import com.amazondata.daydata.dto.DayTrend;
import com.amazondata.daydata.mapper.DayDataMapper;
import com.amazondata.daydata.service.DayDataService;
import com.amazondata.daydata.support.DayMetrics;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class DayDataServiceImpl implements DayDataService {

    /** 详情趋势图展示的天数。 */
    private static final int TREND_DAYS = 7;

    /** 列表列顺序，与旧页面保持一致。 */
    private static final List<String> COLUMNS = List.of(
            "id", "name", "operation", "link", "picture", "asin_country", "asin", "country",
            "country_name", "buy_box", "price", "deal", "star", "reviews", "bsr",
            "follow_sale", "inventory", "count_day");

    private static final Set<String> DEAL_TYPES = Set.of("price_discount", "coupon", "promotion");

    private final DayDataMapper mapper;
    private final ObjectMapper objectMapper;

    public DayDataServiceImpl(DayDataMapper mapper, ObjectMapper objectMapper) {
        this.mapper = mapper;
        this.objectMapper = objectMapper;
    }

    @Override
    public DayDataPage page(int page, int pageSize, String search, String operation, String date, String metric) {
        int current = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), 200);
        String keyword = search == null ? "" : search.trim().toLowerCase();
        String normalizedMetric = DayMetrics.METRIC_FILTERS.contains(metric) ? metric : "all";
        String scope = CurrentUser.operationScope();

        LocalDate latest = mapper.selectLatestDay();
        LocalDate targetDay = resolveDate(date, latest);

        List<Map<String, Object>> records = new ArrayList<>();
        Map<Long, Map<String, Object>> previousById = new LinkedHashMap<>();
        if (targetDay != null) {
            records = mapper.selectDayRecords(targetDay, trim(operation), scope);
            List<Long> dataIds = records.stream()
                    .map(record -> ((Number) record.get("data_id")).longValue())
                    .distinct()
                    .toList();
            if (!dataIds.isEmpty()) {
                for (Map<String, Object> previous : mapper.selectPreviousRecords(dataIds, targetDay)) {
                    previousById.put(((Number) previous.get("data_id")).longValue(), previous);
                }
            }
        }

        Map<String, Integer> summary = new LinkedHashMap<>();
        DayMetrics.SUMMARY_KEYS.forEach(key -> summary.put(key, 0));

        List<Map<String, Object>> matched = new ArrayList<>();
        for (Map<String, Object> record : records) {
            long dataId = ((Number) record.get("data_id")).longValue();
            Map<String, Boolean> flags = DayMetrics.flags(record, previousById.get(dataId));
            List<Map<String, Object>> tags = DayMetrics.tags(flags);

            if (!keyword.isEmpty() && !matchesSearch(record, keyword, tags)) {
                continue;
            }
            summary.keySet().forEach(key -> {
                if (Boolean.TRUE.equals(flags.get(key))) {
                    summary.merge(key, 1, Integer::sum);
                }
            });
            Set<String> groups = new java.util.LinkedHashSet<>();
            tags.forEach(tag -> groups.add(String.valueOf(tag.get("group"))));
            boolean hasRisk = groups.contains("risk");
            boolean hasAttention = groups.contains("attention");
            if (hasRisk) {
                summary.merge("risk_count", 1, Integer::sum);
            }
            // 风险优先：同时命中风险与关注的只算风险，不重复计入关注
            if (hasAttention && !hasRisk) {
                summary.merge("attention_count", 1, Integer::sum);
            }

            if (matchesMetric(flags, normalizedMetric, groups)) {
                matched.add(serializeRow(record, flags, tags));
            }
        }

        long total = matched.size();
        int from = Math.min((current - 1) * size, matched.size());
        int to = Math.min(from + size, matched.size());
        List<Map<String, Object>> rows = matched.subList(from, to);

        return new DayDataPage(List.copyOf(rows), summary, normalizedMetric, DayMetrics.definitions(),
                total, current, size, Math.max((total + size - 1) / size, 1),
                targetDay == null ? "" : targetDay.toString(),
                latest == null ? "" : latest.toString());
    }

    @Override
    public DayTrend trend(long dataId, String endDate) {
        LocalDate end = endDate == null || endDate.isBlank()
                ? mapper.selectLatestDay()
                : parseDate(endDate);
        if (end == null) {
            throw BizException.badRequest("暂无日数据");
        }
        LocalDate start = end.minusDays(TREND_DAYS - 1L);

        Map<String, Map<String, Object>> byDay = new LinkedHashMap<>();
        for (Map<String, Object> record : mapper.selectTrend(dataId, start, end)) {
            byDay.put(RowValues.text(record.get("count_day")), record);
        }

        List<Map<String, Object>> points = new ArrayList<>();
        for (LocalDate day = start; !day.isAfter(end); day = day.plusDays(1)) {
            String key = day.toString();
            Map<String, Object> record = byDay.get(key);
            boolean hasBuyBox = record != null && "1".equals(RowValues.text(record.get("buy_box")));
            Map<String, Object> point = new LinkedHashMap<>();
            point.put("count_day", key);
            point.put("price", hasBuyBox ? RowValues.serialize(record.get("price")) : "");
            point.put("price_value", hasBuyBox ? DayMetrics.parseFloatMetric(record.get("price")) : null);
            point.put("bsr", record == null ? "" : RowValues.serialize(record.get("bsr")));
            point.put("bsr_value", record == null ? null : DayMetrics.parseIntMetric(record.get("bsr")));
            point.put("reviews", record == null ? "" : RowValues.serialize(record.get("reviews")));
            point.put("reviews_value", record == null ? null : DayMetrics.parseIntMetric(record.get("reviews")));
            point.put("star", record == null ? "" : RowValues.serialize(record.get("star")));
            point.put("star_value", record == null ? null : DayMetrics.parseFloatMetric(record.get("star")));
            points.add(point);
        }
        return new DayTrend(dataId, start.toString(), end.toString(), points);
    }

    /** 未指定日期时默认展示库里最新一天，避免打开页面就是空白。 */
    private LocalDate resolveDate(String date, LocalDate latest) {
        if (date != null && !date.isBlank()) {
            return parseDate(date);
        }
        return latest != null ? latest : LocalDate.now();
    }

    private LocalDate parseDate(String date) {
        try {
            return LocalDate.parse(date.trim());
        } catch (DateTimeParseException ex) {
            throw BizException.badRequest("日期格式应为 YYYY-MM-DD");
        }
    }

    private boolean matchesMetric(Map<String, Boolean> flags, String metric, Set<String> groups) {
        if ("all".equals(metric)) {
            return true;
        }
        if ("risk".equals(metric)) {
            return groups.contains("risk");
        }
        if ("attention".equals(metric)) {
            return groups.contains("attention") && !groups.contains("risk");
        }
        return Boolean.TRUE.equals(flags.get(metric));
    }

    /** 搜索覆盖产品、运营、ASIN、国家与标签；也支持直接搜「风险项」「关注项」。 */
    private boolean matchesSearch(Map<String, Object> record, String keyword, List<Map<String, Object>> tags) {
        if ("风险项".equals(keyword) || "risk".equals(keyword)) {
            return tags.stream().anyMatch(tag -> "risk".equals(tag.get("group")));
        }
        if ("关注项".equals(keyword) || "attention".equals(keyword)) {
            return tags.stream().anyMatch(tag -> "attention".equals(tag.get("group")));
        }
        List<String> values = new ArrayList<>();
        for (String field : List.of("name", "operation", "asin", "asin_country", "country", "country_name")) {
            values.add(RowValues.text(record.get(field)));
        }
        tags.forEach(tag -> {
            values.add(String.valueOf(tag.get("label")));
            values.add(String.valueOf(tag.get("key")));
        });
        return values.stream().anyMatch(value -> value.toLowerCase().contains(keyword));
    }

    private Map<String, Object> serializeRow(Map<String, Object> record,
                                             Map<String, Boolean> flags,
                                             List<Map<String, Object>> tags) {
        Map<String, Object> row = new LinkedHashMap<>();
        for (String column : COLUMNS) {
            row.put(column, RowValues.serialize(record.get(column)));
        }
        row.put("data_id", RowValues.serialize(record.get("data_id")));

        String buyBox = RowValues.text(record.get("buy_box"));
        row.put("buy_box", "0".equals(buyBox) || "1".equals(buyBox) ? buyBox : "");
        // 没有购物车时不展示价格，避免展示误导性数据
        if (!"1".equals(row.get("buy_box"))) {
            row.put("price", "");
        }
        row.put("metric_flags", flags);
        row.put("tags", tags);
        row.put("tag_keys", tags.stream().map(tag -> tag.get("key")).toList());
        row.put("deal", parseDeals(record.get("deal")));
        return row;
    }

    /** deal 字段是 JSON 数组，仅保留折扣 / 优惠券 / 促销三类。 */
    private List<Map<String, Object>> parseDeals(Object raw) {
        String text = RowValues.text(raw);
        if (text.isEmpty()) {
            return List.of();
        }
        try {
            List<?> parsed = objectMapper.readValue(text, List.class);
            List<Map<String, Object>> deals = new ArrayList<>();
            for (Object item : parsed) {
                if (item instanceof Map<?, ?> map
                        && DEAL_TYPES.contains(String.valueOf(map.get("type")))
                        && map.get("label") != null
                        && !String.valueOf(map.get("label")).isEmpty()) {
                    Map<String, Object> deal = new LinkedHashMap<>();
                    deal.put("type", String.valueOf(map.get("type")));
                    deal.put("label", String.valueOf(map.get("label")));
                    deals.add(deal);
                }
            }
            return deals;
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String trim(String value) {
        return value == null ? "" : value.trim();
    }
}