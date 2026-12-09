package com.amazondata.daydata.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 日数据（asin_day_data）只读查询。不含任何拉取/爬虫逻辑。
 *
 * <p>scope 为数据权限范围：非空时只看 amazon_data.operation 为空或等于该值的商品。</p>
 */
@Mapper
public interface DayDataMapper {

    /** 库里最新一天的日期，用于默认展示日期。 */
    LocalDate selectLatestDay();

    /** 指定日期、且数据范围内的日数据明细。 */
    List<Map<String, Object>> selectDayRecords(@Param("day") LocalDate day,
                                               @Param("operation") String operation,
                                               @Param("scope") String scope);

    /** 每个商品在该日期之前、最近一条有数据的记录，用于打对比标签。 */
    List<Map<String, Object>> selectPreviousRecords(@Param("dataIds") List<Long> dataIds,
                                                    @Param("day") LocalDate day);

    /** 商品近 N 天的趋势点。 */
    List<Map<String, Object>> selectTrend(@Param("dataId") long dataId,
                                          @Param("start") LocalDate start,
                                          @Param("end") LocalDate end);
}