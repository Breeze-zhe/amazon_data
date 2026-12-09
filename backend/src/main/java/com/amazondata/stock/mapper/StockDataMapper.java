package com.amazondata.stock.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/**
 * 库存跟进（stock_data）读写。
 *
 * <p>scope 为数据权限范围：非空时只返回 amazon_data.operation 等于该值的记录。</p>
 */
@Mapper
public interface StockDataMapper {

    List<Map<String, Object>> selectPage(@Param("search") String search,
                                         @Param("metric") String metric,
                                         @Param("scope") String scope,
                                         @Param("limit") int limit,
                                         @Param("offset") int offset);

    long count(@Param("search") String search,
               @Param("metric") String metric,
               @Param("scope") String scope);

    Map<String, Object> selectSummary(@Param("scope") String scope);

    String selectLatestDate();

    List<Map<String, Object>> selectHistory(@Param("sellerSku") String sellerSku,
                                            @Param("scope") String scope);

    List<Map<String, Object>> selectProductsBySkus(@Param("skus") List<String> skus);

    List<Map<String, Object>> selectTableColumns(@Param("table") String table);
}