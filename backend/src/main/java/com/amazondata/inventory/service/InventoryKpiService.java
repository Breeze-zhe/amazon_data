package com.amazondata.inventory.service;

import com.amazondata.inventory.dto.InventoryKpi;

/**
 * 库存基础概览：核心库存 KPI（运营维度 / 区域维度）。
 */
public interface InventoryKpiService {

    /** 运营维度核心库存 KPI（按运营分组；operation 为空表示全部，数据权限由登录用户决定）。 */
    InventoryKpi byOperation(String operation);

    /** 区域维度核心库存 KPI（按区域分组；operation 为运营筛选，空表示全部）。 */
    InventoryKpi byRegion(String operation);

    /** 库存导入后清空 KPI 缓存。 */
    void clearCache();
}
