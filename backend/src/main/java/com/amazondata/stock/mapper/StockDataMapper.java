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

    /** 按周次删除旧数据，供重复导入时保证幂等。返回删除行数。 */
    int deleteByWeek(@Param("weekLabel") String weekLabel);

    /** 看板：最近 N 周的周次列表（降序），元素为 {week_label, stock_date}。 */
    List<Map<String, Object>> selectWeekLabels(@Param("limit") int limit,
                                               @Param("scope") String scope);

    /** 看板：分页取当前筛选条件下的 SKU 列表。 */
    List<String> selectMatrixSkus(@Param("weekLabels") List<String> weekLabels,
                                 @Param("search") String search,
                                 @Param("metric") String metric,
                                 @Param("scope") String scope,
                                 @Param("limit") int limit,
                                 @Param("offset") int offset);

    /** 看板：按 SKU 列表拉取指定周次的全部明细，由 Service 组装成矩阵。 */
    List<Map<String, Object>> selectMatrixRows(@Param("weekLabels") List<String> weekLabels,
                                               @Param("skus") List<String> skus,
                                               @Param("scope") String scope);

    /** 看板：符合筛选条件的 SKU 总数。 */
    long countMatrixSkus(@Param("weekLabels") List<String> weekLabels,
                         @Param("search") String search,
                         @Param("metric") String metric,
                         @Param("scope") String scope);

    /** 看板：顶部汇总指标（SKU 总数与各异常计数）。 */
    Map<String, Object> selectMatrixSummary(@Param("weekLabels") List<String> weekLabels,
                                            @Param("search") String search,
                                            @Param("metric") String metric,
                                            @Param("scope") String scope);
}