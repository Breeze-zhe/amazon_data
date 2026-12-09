package com.amazondata.auth.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/**
 * 登录与角色读取。
 */
@Mapper
public interface AuthMapper {

    Map<String, Object> selectUserByUsername(@Param("username") String username);

    Map<String, Object> selectUserById(@Param("id") long id);

    List<Map<String, Object>> selectRolesByUserId(@Param("userId") long userId);

    List<Map<String, Object>> selectRoles();

    int updateLastLogin(@Param("id") long id);
}