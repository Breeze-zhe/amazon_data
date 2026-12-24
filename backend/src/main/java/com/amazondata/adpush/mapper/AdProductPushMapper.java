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

    /** 广告监控分页列表。 */
    List<Map<String, Object>> selectPage(@Param("search") String search,
                                         @Param("statDate") String statDate,
                                         @Param("country") String country,
                                         @Param("limit") int limit,
                                         @Param("offset") int offset);

    long count(@Param("search") String search,
               @Param("statDate") String statDate,
               @Param("country") String country);

    /** 顶部汇总指标。 */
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
}
