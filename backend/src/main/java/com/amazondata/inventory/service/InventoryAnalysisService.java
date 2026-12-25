package com.amazondata.inventory.service;

import com.amazondata.inventory.dto.InventoryAnalysis;
import com.amazondata.inventory.dto.InventoryForecast;

/**
 * 库存分析：断货预测与忽略管理。
 */
public interface InventoryAnalysisService {

    /**
     * 断货预测列表。
     *
     * @param category 分类（空表示全部命中分类的 SKU）
     * @param search   关键字
     * @param ignored  是否查看「已忽略」列表
     */
    InventoryAnalysis analysis(String category, String search, boolean ignored);

    /** 忽略 / 取消忽略一个 SKU。 */
    void setIgnored(String sellerSkuSite, boolean ignored);

    /**
     * 单个 SKU 的库存预测（批次到货 + 逐日消耗）。
     *
     * @param sellerSkuSite SKU 唯一键
     * @param monthlySales  月销使用值（为空则默认取近 30 天销量）
     * @param days          预测天数（默认 180）
     * @param testsJson     测试货件 JSON 数组（可选，仅本次预测临时生效，不落库）：
     *                      [{quantity, shipDate, transportMode, transitDays, arrivalDate}]
     */
    InventoryForecast forecast(String sellerSkuSite, Integer monthlySales, Integer days, String testsJson);
}
