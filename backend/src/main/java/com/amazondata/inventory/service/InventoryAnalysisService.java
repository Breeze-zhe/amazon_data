package com.amazondata.inventory.service;

import com.amazondata.inventory.dto.InventoryAnalysis;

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
}
