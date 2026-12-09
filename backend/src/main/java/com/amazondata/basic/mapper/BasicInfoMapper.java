package com.amazondata.basic.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/**
 * 基本信息（amazon_data）读写。全部使用动态 SQL，列名与旧系统保持一致，
 * 便于前端直接按 snake_case 渲染。
 *
 * <p>scope 为数据权限范围：非空时只返回 operation 等于该值的记录。</p>
 */
@Mapper
public interface BasicInfoMapper {

    List<Map<String, Object>> selectPage(@Param("search") String search,
                                         @Param("operation") String operation,
                                         @Param("metric") String metric,
                                         @Param("scope") String scope,
                                         @Param("limit") int limit,
                                         @Param("offset") int offset);

    long count(@Param("search") String search,
               @Param("operation") String operation,
               @Param("metric") String metric,
               @Param("scope") String scope);

    Map<String, Object> selectSummary(@Param("scope") String scope);

    List<String> selectOperations(@Param("scope") String scope);

    Map<String, Object> selectById(@Param("id") long id);

    List<Map<String, Object>> selectStatusTags(@Param("scope") String scope);

    List<Map<String, Object>> selectTagsByIds(@Param("ids") List<Integer> ids);

    List<Map<String, Object>> selectAll();

    List<Map<String, Object>> selectTableColumns(@Param("table") String table);
}