package com.amazondata.shipment.service;

import com.amazondata.common.RowValues;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 根据备货表（stock_data）的物流时效字段，重算发运单（amz_shipment_order）的到货日与在途天数。
 *
 * <p>规则：</p>
 * <ol>
 *   <li>按 seller_sku + 账号（发运单 site 即「账号简称」）匹配，取该 SKU+账号最新一周的备货数据；</li>
 *   <li>在途天数 = 交期均值 + 头程配送方式对应的到货天数 + 快递到货天数：
 *       空运 → 空运到货天数；海运（海运快线/海运慢线/快海）→ 快海到货天数；陆运等其他方式不加运输段；</li>
 *   <li>到货日 = 发运日 + 在途天数（发运日取 shipment_date）；</li>
 *   <li>平台订单号状态为 CLOSED 且存在上架完成时间（listing_time）时，到货日取上架完成时间的日期，
 *       在途天数 = 上架完成日期 - 发运日；上架完成时间为空时退回按公式计算。</li>
 * </ol>
 *
 * <p>缺少必要字段（如交期均值 / 对应运输方式天数 / 快递到货天数为空）的记录不做修改，保留原值。</p>
 */
@Service
public class ShipmentArrivalSynchronizer {

    private static final String STOCK_SQL = """
            SELECT k.`seller_sku`, k.`account`, k.`avg_lead_time`, k.`first_leg_method`,
                   k.`air_arrival_days`, k.`fast_sea_arrival_days`, k.`express_arrival_days`
            FROM (
                SELECT d.*, ROW_NUMBER() OVER (
                    PARTITION BY d.`seller_sku`, d.`account`
                    ORDER BY d.`stock_date` DESC, d.`id` DESC
                ) AS rn
                FROM `stock_data` d
                WHERE d.`seller_sku` IS NOT NULL AND d.`seller_sku` <> ''
                  AND d.`account` IS NOT NULL AND d.`account` <> ''
            ) k
            WHERE k.rn = 1
            """;

    private static final String SHIPMENT_SQL = """
            SELECT `id`, `seller_sku`, `site`, `shipment_date`, `platform_order_status`,
                   `listing_time`, `arrival_date`, `in_transit_days`
            FROM `amz_shipment_order`
            """;

    private final JdbcTemplate jdbcTemplate;

    public ShipmentArrivalSynchronizer(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 按最新备货数据重算全部发运单的到货日与在途天数，返回实际更新行数。
     */
    public int syncFromStock() {
        Map<String, StockInfo> stock = loadLatestStock();
        List<Map<String, Object>> shipments = jdbcTemplate.queryForList(SHIPMENT_SQL);
        if (shipments.isEmpty()) {
            return 0;
        }

        List<Object[]> batch = new ArrayList<>();
        for (Map<String, Object> row : shipments) {
            String sellerSku = RowValues.text(row.get("seller_sku"));
            String site = RowValues.text(row.get("site"));
            if (sellerSku.isEmpty() || site.isEmpty()) {
                continue;
            }
            StockInfo info = stock.get(key(sellerSku, site));
            LocalDate shipmentDate = toLocalDate(row.get("shipment_date"));
            String status = RowValues.text(row.get("platform_order_status"));
            LocalDate listingDate = toLocalDate(row.get("listing_time"));

            LocalDate targetArrival = null;
            Integer targetTransit = null;

            if ("CLOSED".equalsIgnoreCase(status) && listingDate != null) {
                targetArrival = listingDate;
                if (shipmentDate != null) {
                    targetTransit = Math.max((int) java.time.temporal.ChronoUnit.DAYS.between(shipmentDate, listingDate), 0);
                }
            } else if (info != null) {
                Integer days = info.inTransitDays();
                if (days != null) {
                    targetTransit = days;
                    if (shipmentDate != null) {
                        targetArrival = shipmentDate.plusDays(days);
                    }
                }
            }

            if (targetArrival == null && targetTransit == null) {
                continue;
            }

            LocalDate currentArrival = toLocalDate(row.get("arrival_date"));
            Integer currentTransit = toInteger(row.get("in_transit_days"));
            LocalDate nextArrival = targetArrival != null ? targetArrival : currentArrival;
            Integer nextTransit = targetTransit != null ? targetTransit : currentTransit;
            if (java.util.Objects.equals(currentArrival, nextArrival)
                    && java.util.Objects.equals(currentTransit, nextTransit)) {
                continue;
            }
            batch.add(new Object[]{
                    nextArrival == null ? null : Date.valueOf(nextArrival),
                    nextTransit,
                    row.get("id")
            });
        }

        if (!batch.isEmpty()) {
            jdbcTemplate.batchUpdate(
                    "UPDATE `amz_shipment_order` SET `arrival_date` = ?, `in_transit_days` = ? WHERE `id` = ?",
                    batch);
        }
        return batch.size();
    }

    private Map<String, StockInfo> loadLatestStock() {
        Map<String, StockInfo> result = new LinkedHashMap<>();
        for (Map<String, Object> row : jdbcTemplate.queryForList(STOCK_SQL)) {
            String sellerSku = RowValues.text(row.get("seller_sku"));
            String account = RowValues.text(row.get("account"));
            if (sellerSku.isEmpty() || account.isEmpty()) {
                continue;
            }
            result.putIfAbsent(key(sellerSku, account), new StockInfo(
                    decimal(row.get("avg_lead_time")),
                    RowValues.text(row.get("first_leg_method")),
                    decimal(row.get("air_arrival_days")),
                    decimal(row.get("fast_sea_arrival_days")),
                    decimal(row.get("express_arrival_days"))
            ));
        }
        return result;
    }

    private String key(String sellerSku, String site) {
        return sellerSku.trim().toLowerCase(Locale.ROOT) + "|" + site.trim().toLowerCase(Locale.ROOT);
    }

    private BigDecimal decimal(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal decimal) {
            return decimal;
        }
        return RowValues.decimal(RowValues.text(value));
    }

    private Integer toInteger(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(RowValues.text(value));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private LocalDate toLocalDate(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof LocalDate date) {
            return date;
        }
        if (value instanceof java.sql.Date date) {
            return date.toLocalDate();
        }
        if (value instanceof Timestamp timestamp) {
            return timestamp.toLocalDateTime().toLocalDate();
        }
        if (value instanceof java.time.LocalDateTime dateTime) {
            return dateTime.toLocalDate();
        }
        String text = RowValues.text(value);
        if (text.isEmpty()) {
            return null;
        }
        return LocalDate.parse(text.length() > 10 ? text.substring(0, 10) : text);
    }

    /** 一个 seller_sku + 账号 的最新备货时效信息。 */
    private record StockInfo(BigDecimal avgLeadTime, String firstLegMethod,
                             BigDecimal airDays, BigDecimal fastSeaDays, BigDecimal expressDays) {

        /** 在途天数 = 交期均值 + 对应运输方式天数 + 快递到货天数；缺少必要字段返回 null。 */
        Integer inTransitDays() {
            if (avgLeadTime == null || expressDays == null) {
                return null;
            }
            String method = firstLegMethod == null ? "" : firstLegMethod.trim();
            BigDecimal transportDays = BigDecimal.ZERO;
            if (method.contains("空运")) {
                if (airDays == null) {
                    return null;
                }
                transportDays = airDays;
            } else if (method.contains("海运") || method.contains("快海")) {
                if (fastSeaDays == null) {
                    return null;
                }
                transportDays = fastSeaDays;
            }
            // 陆运等其他头程方式不叠加运输段天数
            BigDecimal total = avgLeadTime.add(transportDays).add(expressDays);
            return total.setScale(0, RoundingMode.HALF_UP).intValue();
        }
    }
}
