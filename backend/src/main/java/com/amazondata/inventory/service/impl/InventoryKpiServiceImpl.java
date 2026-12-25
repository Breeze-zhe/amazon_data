package com.amazondata.inventory.service.impl;

import com.amazondata.auth.CurrentUser;
import com.amazondata.common.RowValues;
import com.amazondata.inventory.dto.InventoryKpi;
import com.amazondata.inventory.dto.InventoryKpiRow;
import com.amazondata.inventory.mapper.InventoryDataMapper;
import com.amazondata.inventory.service.InventoryKpiService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 库存基础概览：核心库存 KPI（运营维度 / 区域维度）。
 *
 * <p>两个口径均基于最近一次导入日期的库存快照，按运营或区域先汇总数量金额，再计算占比：
 * 库龄90+占比 = 库龄90+金额 ÷ 在库库存金额；冗余占比 = 冗余金额 ÷ 在库库存金额。
 * 结果按「用户数据权限 + 运营筛选」缓存，库存导入成功后清空缓存。</p>
 */
@Service
public class InventoryKpiServiceImpl implements InventoryKpiService {

    /** 查询结果缓存：key = "by-operation|by-region + scope + operation"，库存导入后清空 */
    private final Map<String, InventoryKpi> cache = new ConcurrentHashMap<>();

    private final InventoryDataMapper mapper;

    public InventoryKpiServiceImpl(InventoryDataMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public InventoryKpi byOperation(String operation) {
        String op = normalize(operation);
        String scope = normalizeScope();
        String key = "op|" + (scope == null ? "" : scope) + "|" + op;
        return cache.computeIfAbsent(key, k -> build(mapper.selectKpiByOperation(op, scope), op, true));
    }

    @Override
    public InventoryKpi byRegion(String operation) {
        String op = normalize(operation);
        String scope = normalizeScope();
        String key = "region|" + (scope == null ? "" : scope) + "|" + op;
        return cache.computeIfAbsent(key, k -> build(mapper.selectKpiByRegion(op, scope), op, false));
    }

    @Override
    public void clearCache() {
        cache.clear();
    }

    /** 行数据 → KPI 行并追加总计行（总计由各行累加得到，占比按总计金额重算）。 */
    private InventoryKpi build(List<Map<String, Object>> records, String operation, boolean byOperation) {
        List<InventoryKpiRow> rows = new ArrayList<>();
        long totalQty90 = 0;
        BigDecimal totalAmount90 = BigDecimal.ZERO;
        long totalRedundantQty = 0;
        BigDecimal totalRedundantAmount = BigDecimal.ZERO;
        BigDecimal totalInStockAmount = BigDecimal.ZERO;

        for (Map<String, Object> record : records) {
            String name = RowValues.text(record.get("name"));
            if (name.isEmpty()) {
                name = byOperation ? "未分配" : "其他";
            }
            long qty90 = RowValues.intValue(record.get("qty90"), 0);
            BigDecimal amount90 = decimal(record.get("amount90"));
            long redundantQty = RowValues.intValue(record.get("redundant_qty"), 0);
            BigDecimal redundantAmount = decimal(record.get("redundant_amount"));
            BigDecimal inStockAmount = decimal(record.get("in_stock_amount"));

            rows.add(new InventoryKpiRow(name, qty90, amount90, ratio(amount90, inStockAmount),
                    redundantQty, redundantAmount, ratio(redundantAmount, inStockAmount), inStockAmount));

            totalQty90 += qty90;
            totalAmount90 = totalAmount90.add(amount90);
            totalRedundantQty += redundantQty;
            totalRedundantAmount = totalRedundantAmount.add(redundantAmount);
            totalInStockAmount = totalInStockAmount.add(inStockAmount);
        }

        String importDate = mapper.selectLatestImportDate();
        InventoryKpiRow total = new InventoryKpiRow("总计", totalQty90, totalAmount90,
                ratio(totalAmount90, totalInStockAmount), totalRedundantQty, totalRedundantAmount,
                ratio(totalRedundantAmount, totalInStockAmount), totalInStockAmount);
        return new InventoryKpi(importDate == null ? "" : importDate, operation, rows, total);
    }

    private static BigDecimal decimal(Object value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        if (value instanceof BigDecimal decimal) {
            return decimal;
        }
        try {
            return new BigDecimal(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            return BigDecimal.ZERO;
        }
    }

    /** 占比（%），保留两位小数；分母为 0 时返回 0。 */
    private static BigDecimal ratio(BigDecimal numerator, BigDecimal denominator) {
        if (numerator == null || denominator == null || denominator.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return numerator.multiply(BigDecimal.valueOf(100))
                .divide(denominator, 2, RoundingMode.HALF_UP);
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim();
    }

    private static String normalizeScope() {
        String scope = CurrentUser.operationScope();
        if (scope == null || scope.trim().isEmpty()) {
            return null;
        }
        return scope.trim();
    }
}
