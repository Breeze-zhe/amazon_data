package com.amazondata.order.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 订单列表：amz_order_asin_day 与 amazon_data 的组合查询。
 *
 * <p>scope 为数据权限范围：非空时只返回 amazon_data.operation 等于该值的商品订单。</p>
 */
@Mapper
public interface OrderMapper {

    LocalDate selectLatestOrderDay();

    long countProducts(@Param("operation") String operation,
                       @Param("asin") String asin,
                       @Param("countryName") String countryName,
                       @Param("scope") String scope);

    List<Map<String, Object>> selectProducts(@Param("operation") String operation,
                                             @Param("asin") String asin,
                                             @Param("countryName") String countryName,
                                             @Param("scope") String scope,
                                             @Param("latestDay") LocalDate latestDay,
                                             @Param("limit") int limit,
                                             @Param("offset") int offset);

    List<Map<String, Object>> selectDaily(@Param("keys") List<String> keys,
                                          @Param("start") LocalDate start,
                                          @Param("end") LocalDate end);

    List<Map<String, Object>> selectOperations(@Param("keys") List<String> keys,
                                               @Param("start") LocalDate start,
                                               @Param("end") LocalDate end);

    List<String> selectOperationFilters(@Param("scope") String scope);

    List<String> selectSiteFilters();

    /** 指定 ASIN+国家 中、属于当前数据范围的商品数量（用于趋势图鉴权）。 */
    long countScopedProducts(@Param("asinCountry") String asinCountry,
                             @Param("scope") String scope);

    List<Map<String, Object>> selectHistory(@Param("asinCountry") String asinCountry,
                                            @Param("start") LocalDate start,
                                            @Param("end") LocalDate end);

    /** 数据概览：区间内每日总订单量（全表聚合），元素为 {order_day, quantity}。 */
    List<Map<String, Object>> selectDailyTotals(@Param("start") LocalDate start,
                                               @Param("end") LocalDate end);

    /**
     * 数据概览：区间内每日销售额（USD）= 订单量 × 基本信息表链接价格。
     * 订单按 amz_order_asin_day.asin_site 匹配 amazon_data.asin_site 取 price，元素为 {order_day, sales}。
     */
    List<Map<String, Object>> selectDailySales(@Param("start") LocalDate start,
                                               @Param("end") LocalDate end);

    /**
     * 数据概览 · 产品帕累托：区间内各产品销售额（订单量 × 基本信息表价格）降序。
     * 产品名取基本信息表 amazon_data.name（订单按 asin_site 匹配），未匹配时按订单产品名兜底；
     * 元素为 {product, sales, orders}，仅销售额 &gt; 0。
     */
    List<Map<String, Object>> selectParetoSales(@Param("start") LocalDate start,
                                                @Param("end") LocalDate end);

    /**
     * 产品订单数周环比：连续 4 个自然周（w3 最早、w0 为统计周）各产品销量（package_count 求和）。
     * 产品名取基本信息表 name（未匹配时按订单产品名兜底），并带出 link / operation；
     * 元素为 {product_name, link, operation, w3_qty, w2_qty, w1_qty, w0_qty}。
     */
    List<Map<String, Object>> selectProductWeekTotals(@Param("w3s") LocalDate w3s,
                                                      @Param("w3e") LocalDate w3e,
                                                      @Param("w2s") LocalDate w2s,
                                                      @Param("w2e") LocalDate w2e,
                                                      @Param("w1s") LocalDate w1s,
                                                      @Param("w1e") LocalDate w1e,
                                                      @Param("w0s") LocalDate w0s,
                                                      @Param("w0e") LocalDate w0e);

    List<String> selectKnownAsinCountries();

    /** ASIN → 中文国家名（多行，同 ASIN 多国家时优先取启用中的），用于补齐订单 Excel 中未填国家的行。 */
    List<Map<String, Object>> selectCountryLetters();

    int deleteScope(@Param("account") String account, @Param("orderDay") LocalDate orderDay);

    Integer acquireLock(@Param("name") String name, @Param("timeoutSeconds") int timeoutSeconds);

    void releaseLock(@Param("name") String name);
}