package com.amazondata.settings.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/**
 * 标签组 / 标签的配置表读写。
 *
 * <p>scope 为数据权限范围：非空时标签只返回 operation 为空（全局）或等于该值的记录。</p>
 */
@Mapper
public interface TagSettingsMapper {

    List<Map<String, Object>> selectGroups(@Param("search") String search,
                                           @Param("limit") int limit,
                                           @Param("offset") int offset);

    long countGroups(@Param("search") String search);

    Map<String, Object> selectGroupById(@Param("id") long id);

    int insertGroup(@Param("groupName") String groupName,
                    @Param("sortNo") int sortNo,
                    @Param("status") int status,
                    @Param("remark") String remark);

    int updateGroup(@Param("id") long id,
                    @Param("groupName") String groupName,
                    @Param("sortNo") int sortNo,
                    @Param("status") int status,
                    @Param("remark") String remark);

    int deactivateGroup(@Param("id") long id);

    List<Map<String, Object>> selectTags(@Param("search") String search,
                                         @Param("scope") String scope,
                                         @Param("limit") int limit,
                                         @Param("offset") int offset);

    long countTags(@Param("search") String search, @Param("scope") String scope);

    Map<String, Object> selectTagById(@Param("id") long id);

    int insertTag(@Param("groupId") long groupId,
                  @Param("tagName") String tagName,
                  @Param("color") String color,
                  @Param("sortNo") int sortNo,
                  @Param("status") int status,
                  @Param("operation") String operation,
                  @Param("remark") String remark);

    int updateTag(@Param("id") long id,
                  @Param("groupId") long groupId,
                  @Param("tagName") String tagName,
                  @Param("color") String color,
                  @Param("sortNo") int sortNo,
                  @Param("status") int status,
                  @Param("remark") String remark);

    int deactivateTag(@Param("id") long id);

    /** 同连接内取最近一次自增主键（调用方须在事务中）。 */
    long selectLastInsertId();
}