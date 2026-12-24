package com.amazondata.adpush.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 广告推广数据（amz_ad_product_push）读写。
 */
@Mapper
public interface AdProductPushMapper {

    /** 广告监控分页列表（广告组原始粒度，保留兼容）。 */
    List<Map<String, Object>> selectPage(@Param("search") String search,
                                         @Param("statDate") String statDate,
                                         @Param("country") String country,
                                         @Param("limit") int limit,
                                         @Param("offset") int offset);

    long count(@Param("search") String search,
               @Param("statDate") String statDate,
               @Param("country") String country);

    /** 顶部汇总指标（广告组原始粒度，保留兼容）。 */
    Map<String, Object> selectSummary(@Param("search") String search,
                                      @Param("statDate") String statDate,
                                      @Param("country") String country);

    /** 已有数据日期（倒序），供筛选下拉。 */
    List<String> selectDates();

    /** 已有国家/地区，供筛选下拉。 */
    List<String> selectCountries();

    /** 按「日期 + 账号」删除旧数据（导入前覆盖）。 */
    int deleteByDateAccount(@Param("statDate") LocalDate statDate,
                            @Param("account") String account);

    // ------------------------------------------------------------------
    // 产品（基本链接）维度广告看板
    // ------------------------------------------------------------------

    /** 有数据的周期范围（周期起始日 = 数据日期 - 9 天）。 */
    Map<String, Object> selectMetaRange(@Param("scope") String scope);

    /** 筛选项：币种。 */
    List<String> selectMetaCurrencies(@Param("scope") String scope);

    /** 筛选项：广告组合（可按币种限定，避免跨币种组合选中后无数据）。 */
    List<String> selectMetaPortfolios(@Param("currency") String currency,
                                      @Param("scope") String scope);

    /** 产品维度顶部汇总（按筛选条件聚合，不对应分页）。 */
    Map<String, Object> selectDashboardSummary(@Param("start") String start,
                                               @Param("end") String end,
                                               @Param("currency") String currency,
                                               @Param("portfolio") String portfolio,
                                               @Param("search") String search,
                                               @Param("scope") String scope);

    /** 产品广告明细条数（按基本链接 ASIN + 站点账号 + 国家/地区 + 币种 分组）。 */
    long countProducts(@Param("start") String start,
                       @Param("end") String end,
                       @Param("currency") String currency,
                       @Param("portfolio") String portfolio,
                       @Param("search") String search,
                       @Param("scope") String scope);

    /** 产品广告明细分页：关联基本信息表（ASIN + 站点账号 + 国家/地区）取产品名称/SKU，按基本链接汇总。 */
    List<Map<String, Object>> selectProductRows(@Param("start") String start,
                                                @Param("end") String end,
                                                @Param("currency") String currency,
                                                @Param("portfolio") String portfolio,
                                                @Param("search") String search,
                                                @Param("scope") String scope,
                                                @Param("limit") int limit,
                                                @Param("offset") int offset);

    /** 趋势：mode=week 按周（周期起始日）分组，mode=month 按月分组。 */
    List<Map<String, Object>> selectTrend(@Param("mode") String mode,
                                          @Param("start") String start,
                                          @Param("end") String end,
                                          @Param("currency") String currency,
                                          @Param("portfolio") String portfolio,
                                          @Param("search") String search,
                                          @Param("scope") String scope);

    /** 单个基本链接（ASIN + 站点账号 + 国家/地区）的广告组明细条数。 */
    long countAdGroups(@Param("asin") String asin,
                       @Param("country") String country,
                       @Param("site") String site,
                       @Param("start") String start,
                       @Param("end") String end,
                       @Param("currency") String currency,
                       @Param("portfolio") String portfolio,
                       @Param("scope") String scope);

    /** 单个基本链接的广告组明细分页：按广告组合 + 广告活动 + 广告组 + 币种 汇总。 */
    List<Map<String, Object>> selectAdGroups(@Param("asin") String asin,
                                             @Param("country") String country,
                                             @Param("site") String site,
                                             @Param("start") String start,
                                             @Param("end") String end,
                                             @Param("currency") String currency,
                                             @Param("portfolio") String portfolio,
                                             @Param("scope") String scope,
                                             @Param("limit") int limit,
                                             @Param("offset") int offset);
}
