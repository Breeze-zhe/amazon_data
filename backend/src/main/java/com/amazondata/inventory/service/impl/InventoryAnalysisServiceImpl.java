package com.amazondata.inventory.service.impl;

import com.amazondata.auth.CurrentUser;
import com.amazondata.auth.LoginUser;
import com.amazondata.common.BizException;
import com.amazondata.common.RowValues;
import com.amazondata.inventory.dto.InventoryAnalysis;
import com.amazondata.inventory.mapper.InventoryDataMapper;
import com.amazondata.inventory.service.InventoryAnalysisService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 库存分析（断货预测）。
 *
 * <p>口径：
 * <ul>
 *   <li>数据源：amz_inventory_data 最近一次导入日期，一行一个 seller_sku+站点简称；产品名称取自基本信息表；</li>
 *   <li>在售/可售库存 = 在库（in_stock）；在售为 0 即为断货（在库=0）；</li>
 *   <li>日均销 = 订单表 amz_order_asin_day 近 30 天（今天往前 30 天）sku_count 合计 / 30，按 asin + 账号匹配；</li>
 *   <li>在途天数 = 备货表最新一周：交期均值 + 对应头程到货天数（空运→空运到货天数，海运/快海→快海到货天数，陆运等不叠加）+ 快递到货天数；</li>
 *   <li>备货节奏：仅每周三可下单、下单后 8 天发出，发出后在途 N 天到货；</li>
 *   <li>可支撑天数 / 断货倒计时 = floor(在库 / 日均销)，预计断货日 = 今天 + 倒计时；</li>
 *   <li>距最迟备货 = 断货倒计时 − (距下周三 + 8 + 在途天数)；为负表示已来不及常规备货（需空运调拨），
 *       其绝对值即不可避免断货窗口长度（从断货日到最早到货日）；</li>
 *   <li>安全垫 = floor(日均销 × 90)（不出现库龄 90+ 的最大库存），建议发货量 = max(0, 安全垫 − 在库 − 在途)。</li>
 * </ul>
 * 分类（同一 SKU 可同时出现在多个分类）：正在断货（在库=0）／未来不可避免断货窗（距最迟备货&lt;0）／
 * 本周必须备货（距最迟备货&lt;7，含不可避免）／下周三前备货（7~13）／下下周三前备货（14~20）／第4周前备货（21~27）。
 * </p>
 */
@Service
public class InventoryAnalysisServiceImpl implements InventoryAnalysisService {

    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("MM-dd");
    private static final int ORDER_WEEKDAY = 3; // 周三
    private static final int SHIP_DAYS = 8;     // 下单后 8 天发出
    private static final int SAFETY_DAYS = 90;  // 库龄 90 天安全垫
    private static final int SALES_WINDOW_DAYS = 30;

    private static final String CAT_STOCKOUT = "正在断货";
    private static final String CAT_INEVITABLE = "未来不可避免断货窗";
    private static final String CAT_THIS_WEEK = "本周必须备货";
    private static final String CAT_NEXT_WEEK = "下周三前备货";
    private static final String CAT_WEEK_AFTER = "下下周三前备货";
    private static final String CAT_WEEK4 = "第4周前备货";
    private static final List<String> CATEGORIES = List.of(
            CAT_STOCKOUT, CAT_INEVITABLE, CAT_THIS_WEEK, CAT_NEXT_WEEK, CAT_WEEK_AFTER, CAT_WEEK4);

    private final InventoryDataMapper mapper;

    public InventoryAnalysisServiceImpl(InventoryDataMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public InventoryAnalysis analysis(String category, String search, boolean ignored) {
        LocalDate today = LocalDate.now();
        LocalDate nextWednesday = nextWednesday(today);
        long daysToNextWednesday = ChronoUnit.DAYS.between(today, nextWednesday);
        String scope = CurrentUser.operationScope();

        List<Map<String, Object>> inventoryRows = mapper.selectLatestRows(scope);
        String start = today.minusDays(SALES_WINDOW_DAYS - 1).toString();
        String end = today.toString();

        // 近 30 天订单销量：asin|account -> 合计 sku_count
        Map<String, BigDecimal> sales30 = new HashMap<>();
        for (Map<String, Object> row : mapper.selectOrderSales(start, end)) {
            String key = key(RowValues.text(row.get("asin")), RowValues.text(row.get("account")));
            sales30.merge(key, decimal(row.get("total")), BigDecimal::add);
        }

        // 备货表最新一周时效：seller_sku|account -> 在途天数
        Map<String, Integer> leadDaysMap = new HashMap<>();
        for (Map<String, Object> row : mapper.selectLatestLeadTimes()) {
            String key = key(RowValues.text(row.get("seller_sku")), RowValues.text(row.get("account")));
            leadDaysMap.put(key, inTransitDays(row));
        }

        Set<String> ignoredKeys = new HashSet<>();
        for (String key : mapper.selectIgnoredKeys()) {
            if (key != null && !key.isBlank()) {
                ignoredKeys.add(key.trim().toLowerCase(Locale.ROOT));
            }
        }

        // 顶部汇总（全部最近一次导入的行）
        long totalInventory = 0;
        long sellableInventory = 0;
        long inTransitInventory = 0;
        for (Map<String, Object> row : inventoryRows) {
            totalInventory += longValue(row.get("totalInventory"));
            sellableInventory += longValue(row.get("inStock"));
            inTransitInventory += longValue(row.get("inTransit"));
        }

        String keyword = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        String selectedCategory = category == null ? "" : category.trim();
        List<Map<String, Object>> computed = new ArrayList<>();
        int ignoredCount = 0;

        for (Map<String, Object> row : inventoryRows) {
            String sellerSkuSite = RowValues.text(row.get("sellerSkuSite"));
            String sellerSku = RowValues.text(row.get("sellerSku"));
            String asin = RowValues.text(row.get("asin"));
            String siteCode = RowValues.text(row.get("siteCode"));
            boolean isIgnored = ignoredKeys.contains(sellerSkuSite.toLowerCase(Locale.ROOT));
            if (isIgnored) {
                ignoredCount++;
            }

            BigDecimal salesTotal = sales30.getOrDefault(key(asin, siteCode), BigDecimal.ZERO);
            // 日均销：近 30 天销量 / 30（保留 6 位参与后续计算，展示保留 2 位）
            BigDecimal dailyExact = salesTotal.divide(BigDecimal.valueOf(SALES_WINDOW_DAYS), 6, RoundingMode.HALF_UP);

            int inStock = (int) longValue(row.get("inStock"));
            int inTransit = (int) longValue(row.get("inTransit"));
            Integer leadDays = leadDaysMap.get(key(sellerSku, siteCode));

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("sellerSkuSite", sellerSkuSite);
            item.put("productName", RowValues.text(row.get("productName")));
            item.put("sellerSku", sellerSku);
            item.put("sku", RowValues.text(row.get("sku")));
            item.put("asin", asin);
            item.put("siteCode", siteCode);
            item.put("site", RowValues.text(row.get("site")));
            item.put("groupName", RowValues.text(row.get("groupName")));
            item.put("channel", RowValues.text(row.get("channel")));
            item.put("listingStatus", RowValues.text(row.get("listingStatus")));
            item.put("inStock", inStock);
            item.put("inTransit", inTransit);
            item.put("dailySales", dailyExact.setScale(2, RoundingMode.HALF_UP));
            item.put("inTransitDays", leadDays);
            item.put("ignored", isIgnored);

            List<String> tags = new ArrayList<>();
            Integer countdown = null;
            LocalDate stockoutDate = null;
            Integer daysToLatest = null;
            Integer safetyCap = 0;
            int suggestShipQty = 0;
            String windowText = "无销量，无需备货";
            String urgency = "正常";
            String extraTag = "";
            String shortageStart = "";
            Integer shortageDays = null;
            Boolean avoidable = null;

            if (dailyExact.compareTo(BigDecimal.ZERO) > 0) {
                countdown = BigDecimal.valueOf(inStock).divide(dailyExact, 0, RoundingMode.FLOOR).intValue();
                stockoutDate = today.plusDays(countdown);
                int lead = leadDays == null ? 0 : leadDays;
                daysToLatest = countdown - (int) (daysToNextWednesday + SHIP_DAYS + lead);
                safetyCap = dailyExact.multiply(BigDecimal.valueOf(SAFETY_DAYS))
                        .setScale(0, RoundingMode.FLOOR).intValue();
                suggestShipQty = Math.max(0, safetyCap - inStock - inTransit);

                if (inStock == 0) {
                    tags.add(CAT_STOCKOUT);
                }
                if (daysToLatest < 0) {
                    tags.add(CAT_INEVITABLE);
                    tags.add(CAT_THIS_WEEK);
                    windowText = "已来不及，需空运";
                    shortageStart = stockoutDate.format(MD);
                    shortageDays = -daysToLatest;
                    avoidable = false;
                } else if (daysToLatest < 7) {
                    tags.add(CAT_THIS_WEEK);
                } else if (daysToLatest < 14) {
                    tags.add(CAT_NEXT_WEEK);
                } else if (daysToLatest < 21) {
                    tags.add(CAT_WEEK_AFTER);
                } else if (daysToLatest < 28) {
                    tags.add(CAT_WEEK4);
                }

                if (daysToLatest >= 0) {
                    int rawOffset = countdown - SHIP_DAYS - lead;
                    LocalDate candidate = today.plusDays(rawOffset);
                    int back = (candidate.getDayOfWeek().getValue() - ORDER_WEEKDAY + 7) % 7;
                    LocalDate latestWednesday = candidate.minusDays(back);
                    windowText = nextWednesday.format(MD) + " 起可下单，最迟 " + latestWednesday.format(MD) + " 下单";
                    avoidable = true;
                }

                if (inStock == 0) {
                    urgency = "已断货";
                    if (tags.contains(CAT_THIS_WEEK)) {
                        extraTag = "同时本周需备货";
                    }
                } else if (daysToLatest < 0) {
                    urgency = "不可避免断货";
                } else if (!tags.isEmpty()) {
                    urgency = tags.get(0);
                }
            } else if (inStock == 0) {
                // 已断货但无销量：预计断货日按今天、倒计时 0，仍提示需空运调拨
                countdown = 0;
                stockoutDate = today;
                int lead = leadDays == null ? 0 : leadDays;
                daysToLatest = -(int) (daysToNextWednesday + SHIP_DAYS + lead);
                tags.add(CAT_STOCKOUT);
                urgency = "已断货";
                windowText = daysToLatest < 0 ? "已来不及，需空运" : "本周三起可下单";
                if (daysToLatest < 0) {
                    shortageStart = today.format(MD);
                    shortageDays = -daysToLatest;
                    avoidable = false;
                }
            }

            item.put("stockoutDate", stockoutDate == null ? null : stockoutDate.toString());
            item.put("stockoutCountdown", countdown);
            item.put("daysToLatest", daysToLatest);
            item.put("windowText", windowText);
            item.put("safetyCap", safetyCap);
            item.put("suggestShipQty", suggestShipQty);
            item.put("shortageStart", shortageStart);
            item.put("shortageDays", shortageDays);
            item.put("avoidable", avoidable);
            item.put("urgency", urgency);
            item.put("extraTag", extraTag);
            item.put("tags", tags);

            computed.add(item);
        }

        List<Map<String, Object>> categories = new ArrayList<>();
        for (String name : CATEGORIES) {
            long count = computed.stream()
                    .filter(row -> !Boolean.TRUE.equals(row.get("ignored")))
                    .filter(row -> {
                        @SuppressWarnings("unchecked")
                        List<String> rowTags = (List<String>) row.get("tags");
                        return rowTags.contains(name);
                    })
                    .count();
            Map<String, Object> card = new LinkedHashMap<>();
            card.put("key", name);
            card.put("label", name);
            card.put("count", count);
            categories.add(card);
        }

        // 过滤：忽略视图 / 正常视图 + 分类 + 搜索
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : computed) {
            boolean isIgnored = Boolean.TRUE.equals(row.get("ignored"));
            if (isIgnored != ignored) {
                continue;
            }
            @SuppressWarnings("unchecked")
            List<String> rowTags = (List<String>) row.get("tags");
            if (!selectedCategory.isEmpty() && !rowTags.contains(selectedCategory)) {
                continue;
            }
            if (!keyword.isEmpty()) {
                String haystack = (RowValues.text(row.get("sellerSkuSite")) + " "
                        + RowValues.text(row.get("sellerSku")) + " "
                        + RowValues.text(row.get("asin")) + " "
                        + RowValues.text(row.get("productName")) + " "
                        + RowValues.text(row.get("siteCode"))).toLowerCase(Locale.ROOT);
                if (!haystack.contains(keyword)) {
                    continue;
                }
            }
            rows.add(row);
        }

        rows.sort(Comparator
                .comparingInt((Map<String, Object> row) -> {
                    Object countdown = row.get("stockoutCountdown");
                    return countdown == null ? Integer.MAX_VALUE : (Integer) countdown;
                })
                .thenComparingInt(row -> (Integer) row.get("inStock"))
                .thenComparing(row -> {
                    Object daily = row.get("dailySales");
                    return daily == null ? BigDecimal.ZERO : (BigDecimal) daily;
                }, Comparator.reverseOrder()));

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("total_inventory", totalInventory);
        summary.put("sku_count", inventoryRows.size());
        summary.put("sellable_inventory", sellableInventory);
        summary.put("in_transit_inventory", inTransitInventory);

        return new InventoryAnalysis(summary, categories, rows, ignoredCount,
                today.toString(), nextWednesday.toString(), selectedCategory);
    }

    @Override
    public void setIgnored(String sellerSkuSite, boolean ignored) {
        if (sellerSkuSite == null || sellerSkuSite.isBlank()) {
            throw BizException.badRequest("seller_sku_site 不能为空");
        }
        String key = sellerSkuSite.trim();
        if (ignored) {
            LoginUser user = CurrentUser.get();
            mapper.insertIgnore(key, user == null ? null : user.username());
        } else {
            mapper.deleteIgnore(key);
        }
    }

    /** 下一个周三（今天就是周三则取今天，当天可下单）。 */
    private LocalDate nextWednesday(LocalDate today) {
        DayOfWeek dow = today.getDayOfWeek();
        int delta = (ORDER_WEEKDAY - dow.getValue() + 7) % 7;
        return today.plusDays(delta);
    }

    /** 在途天数 = 交期均值 + 对应头程到货天数 + 快递到货天数；缺少交期均值返回 null。 */
    private Integer inTransitDays(Map<String, Object> row) {
        BigDecimal avg = decimal(row.get("avg_lead_time"));
        if (avg == null) {
            return null;
        }
        String method = RowValues.text(row.get("first_leg_method"));
        BigDecimal transport = BigDecimal.ZERO;
        if (method.contains("空运")) {
            transport = decimal(row.get("air_arrival_days"));
        } else if (method.contains("海运") || method.contains("快海")) {
            transport = decimal(row.get("fast_sea_arrival_days"));
        }
        if (transport == null) {
            transport = BigDecimal.ZERO;
        }
        BigDecimal express = decimal(row.get("express_arrival_days"));
        if (express == null) {
            express = BigDecimal.ZERO;
        }
        return avg.add(transport).add(express).setScale(0, RoundingMode.HALF_UP).intValue();
    }

    private String key(String a, String b) {
        return (a == null ? "" : a.trim()).toLowerCase(Locale.ROOT) + "|"
                + (b == null ? "" : b.trim()).toLowerCase(Locale.ROOT);
    }

    private BigDecimal decimal(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal bd) {
            return bd;
        }
        if (value instanceof Number number) {
            return new BigDecimal(number.toString());
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private long longValue(Object value) {
        if (value == null) {
            return 0L;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return new BigDecimal(String.valueOf(value).trim()).longValue();
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }
}
