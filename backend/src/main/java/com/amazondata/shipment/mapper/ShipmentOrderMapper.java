package com.amazondata.shipment.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/**
 * 发运单信息（amz_shipment_order）读写。
 *
 * <p>列表查询的产品名称来自基本信息表 amazon_data.name（按 seller_sku + site
 * 匹配 seller_sku_site），amz_shipment_order 本身不存产品名称。</p>
 */
@Mapper
public interface ShipmentOrderMapper {

    /** 发运单分页列表。 */
    List<Map<String, Object>> selectPage(@Param("search") String search,
                                         @Param("status") String status,
                                         @Param("limit") int limit,
                                         @Param("offset") int offset);

    long count(@Param("search") String search,
               @Param("status") String status);

    /** 顶部汇总指标。 */
    Map<String, Object> selectSummary(@Param("search") String search,
                                      @Param("status") String status);

    /** 状态筛选项（按出现频次倒序）。 */
    List<String> selectStatuses();

    /** 清空发运单表，供全量导入前重置。 */
    int deleteAll();

    /** 基本信息表全部 seller_sku_site，导入时用于过滤。 */
    List<String> selectSellerSkuSites();
}
