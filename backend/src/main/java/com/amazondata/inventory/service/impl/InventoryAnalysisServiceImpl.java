package com.amazondata.inventory.service.impl;

import com.amazondata.auth.CurrentUser;
import com.amazondata.auth.LoginUser;
import com.amazondata.common.BizException;
import com.amazondata.common.RowValues;
import com.amazondata.inventory.dto.InventoryAnalysis;
import com.amazondata.inventory.dto.InventoryForecast;
import com.amazondata.inventory.mapper.InventoryDataMapper;
import com.amazondata.inventory.service.InventoryAnalysisService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.TreeMap;

/**
 * 库存分析（断货预测）。
 *
 * <p>口径：
 * <ul>
 *   <li>数据源：amz_inventory_data 最近一次导入日期，一行一个 seller_sku+站点简称；产品名称取自基本信息表；</li>
 *   <li>在售/可售库存 = 在库（in_stock）；在售为 0 即为断货（在库=0）；</li>
 *   <li>日均销 = 订单表 amz_order_asin_day 近 30 天（今天往前 30 天）sku_count 合计 / 30，按 asin + 账号匹配；</li>
 *   <li>在途天数 = 备货表最新一周：交期均值 + 头程到货天数（按销售建议头程方式：选了空运取空运到货天数，其余/未填统一取快海到货天数）+ 快递到货天数；</li>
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

    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("MM/dd");
    private static final ObjectMapper JSON = new ObjectMapper();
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
            // 已忽略视图展示全部被忽略的 SKU，不受当前分类筛选限制
            if (!ignored && !selectedCategory.isEmpty() && !rowTags.contains(selectedCategory)) {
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
    public InventoryForecast forecast(String sellerSkuSite, Integer monthlySales, Integer days, String testsJson) {
        if (sellerSkuSite == null || sellerSkuSite.isBlank()) {
            throw BizException.badRequest("seller_sku_site 不能为空");
        }
        String key = sellerSkuSite.trim();
        String scope = CurrentUser.operationScope();
        LocalDate today = LocalDate.now();
        int forecastDays = days == null ? 180 : Math.min(Math.max(days, 7), 730);

        Map<String, Object> inv = mapper.selectInventoryRowByKey(key, scope);
        if (inv == null) {
            throw BizException.badRequest("未找到该 SKU 的库存数据：" + key);
        }
        String sellerSku = RowValues.text(inv.get("sellerSku"));
        String asin = RowValues.text(inv.get("asin"));
        String siteCode = RowValues.text(inv.get("siteCode"));
        int inStock = (int) longValue(inv.get("inStock"));
        int inTransit = (int) longValue(inv.get("inTransit"));

        // 近 30 天订单销量
        String start = today.minusDays(SALES_WINDOW_DAYS - 1).toString();
        BigDecimal sales30 = mapper.selectSalesByAsinAccount(asin, siteCode, start, today.toString());
        int sales30d = sales30 == null ? 0 : sales30.setScale(0, RoundingMode.HALF_UP).intValue();

        boolean manual = monthlySales != null && monthlySales > 0;
        int monthlyUsed = manual ? monthlySales : sales30d;
        if (monthlyUsed < 0) {
            monthlyUsed = 0;
        }

        // 备货表时效：在途天数与海运/空运到货天数
        Map<String, Object> leadRow = null;
        for (Map<String, Object> row : mapper.selectLatestLeadTimes()) {
            if (key(RowValues.text(row.get("seller_sku")), RowValues.text(row.get("account")))
                    .equals(key(sellerSku, siteCode))) {
                leadRow = row;
                break;
            }
        }
        Integer leadDays = leadRow == null ? null : inTransitDays(leadRow);
        Integer stockSeaDays = leadRow == null ? null : intOrNull(decimal(leadRow.get("fast_sea_arrival_days")));
        Integer stockAirDays = leadRow == null ? null : intOrNull(decimal(leadRow.get("air_arrival_days")));

        // 发运单批次
        List<Map<String, Object>> shipmentRows = mapper.selectShipmentsBySku(sellerSku, siteCode);
        TreeMap<LocalDate, int[]> closedGroups = new TreeMap<>();
        Map<String, OpenGroup> openGroups = new LinkedHashMap<>();
        List<BigDecimal> seaDaysList = new ArrayList<>();
        List<BigDecimal> airDaysList = new ArrayList<>();
        for (Map<String, Object> row : shipmentRows) {
            int qty = (int) longValue(row.get("quantity"));
            LocalDate arrival = parseDate(row.get("arrival_date"));
            LocalDate shipDate = parseDate(row.get("shipment_date"));
            String type = RowValues.text(row.get("logistics_type"));
            Integer transit = row.get("in_transit_days") == null ? null : intOrNull(decimal(row.get("in_transit_days")));
            if (transit == null) {
                transit = intOrNull(decimal(row.get("calc_days")));
            }
            boolean closed = "CLOSED".equalsIgnoreCase(RowValues.text(row.get("platform_order_status")));
            if (transit != null) {
                if (type.contains("海运")) {
                    seaDaysList.add(BigDecimal.valueOf(transit));
                } else if (type.contains("空运")) {
                    airDaysList.add(BigDecimal.valueOf(transit));
                }
            }
            if (closed) {
                int[] holder = closedGroups.get(arrival);
                if (holder == null) {
                    closedGroups.put(arrival, new int[]{qty});
                } else {
                    holder[0] += qty;
                }
            } else {
                String groupKey = arrival + "|" + type;
                OpenGroup group = openGroups.get(groupKey);
                if (group == null) {
                    group = new OpenGroup(arrival, type, shipDate);
                    openGroups.put(groupKey, group);
                }
                group.quantity += qty;
                if (shipDate != null && (group.shipDate == null || shipDate.isBefore(group.shipDate))) {
                    group.shipDate = shipDate;
                }
                group.transitSum = group.transitSum.add(BigDecimal.valueOf(transit == null ? 0 : transit));
                group.transitCount++;
            }
        }

        // 在途时长：海运/空运分别 = 交期均值 + 对应头程到货天数 + 快递到货天数（优先取备货表最新一周时效）
        Integer seaDays = transitDaysOf(leadRow, "fast_sea_arrival_days");
        if (seaDays == null) {
            seaDays = averageInt(seaDaysList);
        }
        Integer airDays = transitDaysOf(leadRow, "air_arrival_days");
        if (airDays == null) {
            airDays = averageInt(airDaysList);
        }
        Integer leadAvg = leadRow == null ? null : intOrNull(decimal(leadRow.get("avg_lead_time")));
        Integer stockSeaFirst = leadRow == null ? null : intOrNull(decimal(leadRow.get("fast_sea_arrival_days")));
        Integer stockAirFirst = leadRow == null ? null : intOrNull(decimal(leadRow.get("air_arrival_days")));
        Integer stockExpress = leadRow == null ? null : intOrNull(decimal(leadRow.get("express_arrival_days")));

        List<Batch> batches = new ArrayList<>();
        // 在库批次：以库存列表的在库数量为准；能对上发运单已到货批次时按到货日拆分
        int closedTotal = 0;
        for (int[] holder : closedGroups.values()) {
            closedTotal += holder[0];
        }
        if (inStock > 0) {
            if (closedTotal > 0 && closedTotal <= inStock) {
                for (Map.Entry<LocalDate, int[]> entry : closedGroups.entrySet()) {
                    LocalDate date = entry.getKey();
                    batches.add(newBatch("在库(" + (date == null ? "--" : date.format(MD)) + "到货)",
                            entry.getValue()[0], null, "", null, date == null ? today : date, "在库", "发运单"));
                }
                int rest = inStock - closedTotal;
                if (rest > 0) {
                    batches.add(newBatch("在库(其他)", rest, null, "", null, today, "在库", "库存盘点"));
                }
            } else {
                LocalDate lastClosed = closedGroups.isEmpty() ? null : closedGroups.lastKey();
                String name = lastClosed == null ? "在库" : "在库(" + lastClosed.format(MD) + "到货)";
                batches.add(newBatch(name, inStock, null, "", null, lastClosed == null ? today : lastClosed,
                        "在库", "库存盘点"));
            }
        }
        // 在途批次
        int openTotal = 0;
        for (OpenGroup group : openGroups.values()) {
            openTotal += group.quantity;
        }
        int defaultLead = leadDays == null ? 30 : leadDays;
        if (inTransit > 0) {
            if (openTotal > 0 && openTotal <= inTransit) {
                for (OpenGroup group : openGroups.values()) {
                    LocalDate arrival = group.arrival == null ? today.plusDays(defaultLead) : group.arrival;
                    Integer transit = group.transitCount > 0
                            ? group.transitSum.divide(BigDecimal.valueOf(group.transitCount), 0, RoundingMode.HALF_UP).intValue()
                            : leadDays;
                    batches.add(newBatch("在途(" + arrival.format(MD) + "到货)", group.quantity, group.shipDate,
                            group.transportMode, transit, arrival, "在途", "发运单"));
                }
                int rest = inTransit - openTotal;
                if (rest > 0) {
                    LocalDate arrival = today.plusDays(defaultLead);
                    batches.add(newBatch("在途(" + arrival.format(MD) + "到货)", rest, null, "", leadDays,
                            arrival, "在途", "库存盘点"));
                }
            } else if (openTotal > inTransit) {
                LocalDate earliest = null;
                OpenGroup first = null;
                for (OpenGroup group : openGroups.values()) {
                    if (first == null) {
                        first = group;
                    }
                    if (group.arrival != null && (earliest == null || group.arrival.isBefore(earliest))) {
                        earliest = group.arrival;
                    }
                }
                LocalDate arrival = earliest == null ? today.plusDays(defaultLead) : earliest;
                String type = first == null ? "" : first.transportMode;
                Integer transit = first != null && first.transitCount > 0
                        ? first.transitSum.divide(BigDecimal.valueOf(first.transitCount), 0, RoundingMode.HALF_UP).intValue()
                        : leadDays;
                batches.add(newBatch("在途(" + arrival.format(MD) + "到货)", inTransit,
                        first == null ? null : first.shipDate, type, transit, arrival, "在途", "发运单"));
            } else {
                LocalDate arrival = today.plusDays(defaultLead);
                batches.add(newBatch("在途(" + arrival.format(MD) + "到货)", inTransit, null, "", leadDays,
                        arrival, "在途", "库存盘点"));
            }
        }

        // 测试货件（仅本次弹窗会话内临时生效，不落库）：按到货日参与后续 FIFO 消耗模拟
        if (testsJson != null && !testsJson.isBlank()) {
            try {
                List<Map<String, Object>> tests = JSON.readValue(testsJson, new TypeReference<List<Map<String, Object>>>() { });
                int testIndex = 0;
                for (Map<String, Object> item : tests) {
                    int idx = testIndex++;
                    if (item == null) {
                        continue;
                    }
                    int qty = (int) longValue(item.get("quantity"));
                    if (qty <= 0) {
                        continue;
                    }
                    LocalDate shipDate = parseDate(item.get("shipDate"));
                    String mode = RowValues.text(item.get("transportMode"));
                    if (mode.isEmpty()) {
                        mode = "海运";
                    }
                    Integer transit = item.get("transitDays") == null ? null : intOrNull(decimal(item.get("transitDays")));
                    LocalDate arrival = parseDate(item.get("arrivalDate"));
                    if (arrival == null) {
                        if (shipDate != null && transit != null) {
                            arrival = shipDate.plusDays(transit);
                        } else if (transit != null) {
                            arrival = today.plusDays(transit);
                        } else {
                            arrival = today;
                        }
                    }
                    Batch testBatch = newBatch("测试货件（" + qty + "件）", qty, shipDate, mode, transit, arrival,
                            "在途", "测试货件");
                    testBatch.testIndex = idx;
                    batches.add(testBatch);
                }
            } catch (Exception ignored) {
                // 测试货件参数格式异常时忽略，不影响正常预测
            }
        }

        // 按到货日先后 FIFO 模拟逐日消耗
        batches.sort(Comparator.comparing((Batch batch) -> batch.arrivalDate)
                .thenComparing(batch -> batch.status.equals("在库") ? 0 : 1)
                .thenComparing(batch -> batch.name));
        for (Batch batch : batches) {
            batch.remaining = BigDecimal.ZERO;
            batch.arrived = false;
            batch.age90Date = batch.arrivalDate.plusDays(SAFETY_DAYS);
        }

        int horizon = Math.max(forecastDays, 365);
        BigDecimal daily = BigDecimal.valueOf(monthlyUsed)
                .divide(BigDecimal.valueOf(30), 6, RoundingMode.HALF_UP);
        LocalDate stockoutDate = null;
        int shortageDays = 0;
        List<Map<String, Object>> series = new ArrayList<>();
        List<String> ageAlerts = new ArrayList<>();

        for (int d = 0; d <= horizon; d++) {
            LocalDate date = today.plusDays(d);
            for (Batch batch : batches) {
                if (!batch.arrived && !batch.arrivalDate.isAfter(date)) {
                    batch.arrived = true;
                    batch.remaining = BigDecimal.valueOf(batch.quantity);
                }
            }
            BigDecimal demand = daily;
            // 曲线记录当天开始时的库存（在途到货后、当天消耗前）
            BigDecimal totalRemaining = BigDecimal.ZERO;
            for (Batch batch : batches) {
                totalRemaining = totalRemaining.add(batch.remaining);
            }
            if (d <= forecastDays) {
                List<Integer> perBatch = new ArrayList<>();
                for (Batch batch : batches) {
                    perBatch.add(batch.remaining.setScale(0, RoundingMode.FLOOR).intValue());
                }
                Map<String, Object> point = new LinkedHashMap<>();
                point.put("date", date.toString());
                point.put("total", totalRemaining.setScale(0, RoundingMode.FLOOR).intValue());
                point.put("remaining", perBatch);
                series.add(point);
            }
            for (Batch batch : batches) {
                if (demand.compareTo(BigDecimal.ZERO) <= 0) {
                    break;
                }
                if (batch.remaining.compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                if (batch.remaining.compareTo(demand) <= 0) {
                    demand = demand.subtract(batch.remaining);
                    batch.remaining = BigDecimal.ZERO;
                } else {
                    batch.remaining = batch.remaining.subtract(demand);
                    demand = BigDecimal.ZERO;
                }
            }
            BigDecimal totalAfter = BigDecimal.ZERO;
            for (Batch batch : batches) {
                totalAfter = totalAfter.add(batch.remaining);
            }
            int totalInt = totalAfter.setScale(0, RoundingMode.FLOOR).intValue();
            if (monthlyUsed > 0 && totalInt <= 0) {
                if (stockoutDate == null) {
                    stockoutDate = date;
                }
                if (d < forecastDays) {
                    shortageDays++;
                }
            }
            for (Batch batch : batches) {
                if (batch.arrived && batch.quantity > 0 && batch.depleteDate == null
                        && batch.remaining.compareTo(BigDecimal.ZERO) <= 0) {
                    batch.depleteDate = date;
                    batch.daysAfterArrival = (int) ChronoUnit.DAYS.between(batch.arrivalDate, date);
                }
                if (batch.arrived && batch.age90Date.equals(date) && batch.remainingAtAge90 == null) {
                    batch.remainingAtAge90 = batch.remaining.setScale(0, RoundingMode.FLOOR).intValue();
                }
            }
        }

        // 批次明细 + 库龄90天预警
        List<Map<String, Object>> batchRows = new ArrayList<>();
        LocalDate forecastEnd = today.plusDays(forecastDays);
        for (Batch batch : batches) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", batch.name);
            row.put("quantity", batch.quantity);
            row.put("shipDate", batch.shipDate == null ? "" : batch.shipDate.toString());
            row.put("transportMode", batch.transportMode);
            row.put("transitDays", batch.transitDays);
            row.put("arrivalDate", batch.arrivalDate.toString());
            row.put("depleteDate", batch.depleteDate == null ? "" : batch.depleteDate.toString());
            row.put("daysAfterArrival", batch.daysAfterArrival);
            row.put("status", batch.status);
            row.put("source", batch.source);
            row.put("testIndex", batch.testIndex);
            row.put("age90Date", batch.age90Date.toString());
            row.put("remainingAtAge90", batch.remainingAtAge90);
            batchRows.add(row);

            if (batch.remainingAtAge90 != null && batch.remainingAtAge90 > 0
                    && !batch.age90Date.isBefore(today) && !batch.age90Date.isAfter(forecastEnd)) {
                ageAlerts.add("批次「" + batch.name + "」将于" + batch.age90Date
                        + "达到库龄90天，预计仍有" + batch.remainingAtAge90 + "件未售出");
            }
        }

        List<Map<String, Object>> alerts = new ArrayList<>();
        if (monthlyUsed <= 0) {
            alerts.add(alert("info", "近30天无销量且未设置月销，无法预测断货"));
        } else if (stockoutDate != null) {
            alerts.add(alert("danger", "预计" + stockoutDate + "断货，预测期内共" + shortageDays + "天无库存"));
        } else {
            alerts.add(alert("success", "预测期内（" + forecastDays + "天）库存充足，不会断货"));
        }
        for (String text : ageAlerts) {
            alerts.add(alert("warning", text));
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("sellerSkuSite", RowValues.text(inv.get("sellerSkuSite")));
        summary.put("productName", RowValues.text(inv.get("productName")));
        summary.put("sellerSku", sellerSku);
        summary.put("asin", asin);
        summary.put("siteCode", siteCode);
        summary.put("site", RowValues.text(inv.get("site")));
        summary.put("inStock", inStock);
        summary.put("inTransitTotal", inTransit);
        summary.put("sales30d", sales30d);
        summary.put("monthlySalesUsed", monthlyUsed);
        summary.put("monthlySalesManual", manual);
        summary.put("dailySales", daily.setScale(2, RoundingMode.HALF_UP));
        summary.put("forecastDays", forecastDays);
        summary.put("stockoutDate", stockoutDate == null ? "" : stockoutDate.toString());
        summary.put("shortageDays", shortageDays);
        summary.put("stockoutCountdown", stockoutDate == null ? null
                : (int) ChronoUnit.DAYS.between(today, stockoutDate));

        Map<String, Object> transitDays = new LinkedHashMap<>();
        transitDays.put("sea", seaDays);
        transitDays.put("air", airDays);
        transitDays.put("sea_lead", leadAvg);
        transitDays.put("sea_first", stockSeaFirst);
        transitDays.put("sea_express", stockExpress);
        transitDays.put("air_lead", leadAvg);
        transitDays.put("air_first", stockAirFirst);
        transitDays.put("air_express", stockExpress);

        return new InventoryForecast(summary, transitDays, alerts, batchRows, series);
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

    /** 指定头程方式的在途天数 = 交期均值 + 对应头程到货天数 + 快递到货天数；缺少交期均值或头程天数返回 null。 */
    private Integer transitDaysOf(Map<String, Object> row, String transportField) {
        if (row == null) {
            return null;
        }
        BigDecimal avg = decimal(row.get("avg_lead_time"));
        BigDecimal transport = decimal(row.get(transportField));
        if (avg == null || transport == null) {
            return null;
        }
        BigDecimal express = decimal(row.get("express_arrival_days"));
        if (express == null) {
            express = BigDecimal.ZERO;
        }
        return avg.add(transport).add(express).setScale(0, RoundingMode.HALF_UP).intValue();
    }

    /** 在途天数 = 交期均值 + 对应头程到货天数 + 快递到货天数；缺少交期均值返回 null。 */
    private Integer inTransitDays(Map<String, Object> row) {
        BigDecimal avg = decimal(row.get("avg_lead_time"));
        if (avg == null) {
            return null;
        }
        // 头程到货天数：按销售建议头程方式（stocking_method）取值，选了空运取空运到货天数，其余（海运/未填写/其他）统一取快海到货天数
        String advice = RowValues.text(row.get("stocking_method"));
        BigDecimal transport = advice.contains("空运")
                ? decimal(row.get("air_arrival_days"))
                : decimal(row.get("fast_sea_arrival_days"));
        if (transport == null) {
            transport = BigDecimal.ZERO;
        }
        BigDecimal express = decimal(row.get("express_arrival_days"));
        if (express == null) {
            express = BigDecimal.ZERO;
        }
        return avg.add(transport).add(express).setScale(0, RoundingMode.HALF_UP).intValue();
    }

    private Map<String, Object> alert(String level, String text) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("level", level);
        item.put("text", text);
        return item;
    }

    private Batch newBatch(String name, int quantity, LocalDate shipDate, String transportMode,
                           Integer transitDays, LocalDate arrivalDate, String status, String source) {
        Batch batch = new Batch();
        batch.name = name;
        batch.quantity = quantity;
        batch.shipDate = shipDate;
        batch.transportMode = transportMode == null ? "" : transportMode;
        batch.transitDays = transitDays;
        batch.arrivalDate = arrivalDate;
        batch.status = status;
        batch.source = source;
        return batch;
    }

    private Integer intOrNull(BigDecimal value) {
        return value == null ? null : value.setScale(0, RoundingMode.HALF_UP).intValue();
    }

    private Integer averageInt(List<BigDecimal> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (BigDecimal value : values) {
            sum = sum.add(value);
        }
        return sum.divide(BigDecimal.valueOf(values.size()), 0, RoundingMode.HALF_UP).intValue();
    }

    private LocalDate parseDate(Object value) {
        String text = RowValues.text(value);
        if (text.isEmpty()) {
            return null;
        }
        if (text.length() > 10) {
            text = text.substring(0, 10);
        }
        try {
            return LocalDate.parse(text.replace('/', '-'));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** 发运单在途批次聚合（按到货日 + 运输方式）。 */
    private static final class OpenGroup {
        private final LocalDate arrival;
        private final String transportMode;
        private LocalDate shipDate;
        private int quantity;
        private BigDecimal transitSum = BigDecimal.ZERO;
        private int transitCount;

        private OpenGroup(LocalDate arrival, String transportMode, LocalDate shipDate) {
            this.arrival = arrival;
            this.transportMode = transportMode;
            this.shipDate = shipDate;
        }
    }

    /** 预测批次（在库批次或到货批次）。 */
    private static final class Batch {
        private String name;
        private int quantity;
        private LocalDate shipDate;
        private String transportMode;
        private Integer transitDays;
        private LocalDate arrivalDate;
        private String status;
        private String source;
        private BigDecimal remaining = BigDecimal.ZERO;
        private boolean arrived;
        private LocalDate depleteDate;
        private Integer daysAfterArrival;
        private LocalDate age90Date;
        private Integer remainingAtAge90;
        private Integer testIndex;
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
