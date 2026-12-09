package com.amazondata.oplog.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 商品操作日志（amz_product_operation_log）读写。
 *
 * <p>scope 为数据权限范围：非空时只返回 amazon_data.operation 等于该值的商品记录。</p>
 */
@Mapper
public interface ProductOperationLogMapper {

    List<Map<String, Object>> selectPage(@Param("search") String search,
                                         @Param("tagId") Long tagId,
                                         @Param("scope") String scope,
                                         @Param("limit") int limit,
                                         @Param("offset") int offset);

    long count(@Param("search") String search,
               @Param("tagId") Long tagId,
               @Param("scope") String scope);

    List<Map<String, Object>> selectTypes(@Param("scope") String scope);

    List<Map<String, Object>> selectProducts(@Param("scope") String scope);

    Map<String, Object> selectProduct(@Param("asinCountry") String asinCountry);

    Map<String, Object> selectEnabledTag(@Param("tagId") long tagId, @Param("scope") String scope);

    int insert(@Param("asin") String asin,
               @Param("asinCountry") String asinCountry,
               @Param("tagId") long tagId,
               @Param("remark") String remark,
               @Param("productInfo") String productInfo,
               @Param("operateDate") LocalDate operateDate);

    int update(@Param("id") long id,
               @Param("asin") String asin,
               @Param("asinCountry") String asinCountry,
               @Param("tagId") long tagId,
               @Param("remark") String remark,
               @Param("productInfo") String productInfo,
               @Param("operateDate") LocalDate operateDate);

    Map<String, Object> selectById(@Param("id") long id);

    long selectLastInsertId();
}