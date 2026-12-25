package com.amazondata.inventory.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.sql.Date;
import java.util.List;
import java.util.Map;

/**
 * 库存列表（amz_inventory_data）读写。
 *
 * <p>数据来自「重点listing报告-导出销售作业Listing列表」CSV，导入时按
 * seller_sku + 站点简称 与基本信息表 amazon_data.seller_sku_site 匹配过滤。</p>
 */
@Mapper
public interface InventoryDataMapper {

    /** 分页列表。scope 为数据权限（运营账号名），null/空表示不限制。 */
    List<Map<String, Object>> selectPage(@Param("search") String search,
                                         @Param("importDate") String importDate,
                                         @Param("siteCode") String siteCode,
                                         @Param("scope") String scope,
                                         @Param("limit") int limit,
                                         @Param("offset") int offset);

    long count(@Param("search") String search,
               @Param("importDate") String importDate,
               @Param("siteCode") String siteCode,
               @Param("scope") String scope);

    /** 顶部汇总指标。 */
    Map<String, Object> selectSummary(@Param("search") String search,
                                      @Param("importDate") String importDate,
                                      @Param("siteCode") String siteCode,
                                      @Param("scope") String scope);

    /** 最近一次导入日期（yyyy-MM-dd），无数据返回 null。 */
    String selectLatestImportDate();

    /** 可筛选的导入日期（倒序）。 */
    List<String> selectImportDates();

    /** 可筛选的站点简称。 */
    List<String> selectSiteCodes(@Param("importDate") String importDate,
                                 @Param("scope") String scope);

    /** 按导入日期删除，供同一天覆盖导入前重置。 */
    int deleteByImportDate(@Param("importDate") Date importDate);

    /** 基本信息表全部 seller_sku_site，导入时用于过滤。 */
    List<String> selectSellerSkuSites();

    /** 最近一次导入日期的全部库存行（含产品名称、数据权限过滤），供库存分析使用。 */
    List<Map<String, Object>> selectLatestRows(@Param("scope") String scope);

    /** 订单近 N 天销量：按 asin + 账号 汇总 sku_count。 */
    List<Map<String, Object>> selectOrderSales(@Param("start") String start,
                                               @Param("end") String end);

    /** 备货表每个 seller_sku+账号 最新一周的交期与到货天数。 */
    List<Map<String, Object>> selectLatestLeadTimes();

    /** 已忽略的 seller_sku_site 列表。 */
    List<String> selectIgnoredKeys();

    /** 忽略一个 SKU，已存在则忽略。 */
    int insertIgnore(@Param("sellerSkuSite") String sellerSkuSite,
                     @Param("createdBy") String createdBy);

    /** 取消忽略一个 SKU。 */
    int deleteIgnore(@Param("sellerSkuSite") String sellerSkuSite);

    /** 按 seller_sku_site 取最近一次导入的库存行（含产品名称、数据权限过滤）。 */
    Map<String, Object> selectInventoryRowByKey(@Param("sellerSkuSite") String sellerSkuSite,
                                                @Param("scope") String scope);

    /** 某 SKU 的发运单批次（按到货日/运输方式聚合前明细）。 */
    List<Map<String, Object>> selectShipmentsBySku(@Param("sellerSku") String sellerSku,
                                                   @Param("site") String site);

    /** 某 ASIN + 账号近 N 天订单销量（sku_count 合计）。 */
    BigDecimal selectSalesByAsinAccount(@Param("asin") String asin,
                                        @Param("account") String account,
                                        @Param("start") String start,
                                        @Param("end") String end);

    /**
     * 库存基础概览 · 运营维度核心库存 KPI：按运营分组。
     * 元素为 {name, qty90, amount90, redundant_qty, redundant_amount, in_stock_amount}。
     * operation 为运营筛选（空表示全部），scope 为数据权限（运营角色）。
     */
    List<Map<String, Object>> selectKpiByOperation(@Param("operation") String operation,
                                                   @Param("scope") String scope);

    /**
     * 库存基础概览 · 区域维度核心库存 KPI：按区域分组。
     * 元素结构同 {@link #selectKpiByOperation}。
     */
    List<Map<String, Object>> selectKpiByRegion(@Param("operation") String operation,
                                                @Param("scope") String scope);
}
