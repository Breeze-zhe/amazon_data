package com.amazondata.user.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/**
 * 用户与角色关联的读写（amz_user / amz_user_role）。
 */
@Mapper
public interface UserMapper {

    List<Map<String, Object>> selectPage(@Param("search") String search,
                                         @Param("limit") int limit,
                                         @Param("offset") int offset);

    long count(@Param("search") String search);

    Map<String, Object> selectById(@Param("id") long id);

    Map<String, Object> selectByUsername(@Param("username") String username);

    List<Map<String, Object>> selectRoleLinks(@Param("userIds") List<Long> userIds);

    List<Map<String, Object>> selectMenuLinks(@Param("userIds") List<Long> userIds);

    List<Long> selectEnabledMenuIds(@Param("ids") List<Long> ids);

    int insert(@Param("username") String username,
               @Param("password") String password,
               @Param("realName") String realName,
               @Param("status") int status,
               @Param("remark") String remark);

    int updateBasic(@Param("id") long id,
                    @Param("realName") String realName,
                    @Param("status") int status,
                    @Param("remark") String remark);

    int updatePassword(@Param("id") long id, @Param("password") String password);

    int deleteRoles(@Param("userId") long userId);

    int insertRole(@Param("userId") long userId, @Param("roleId") long roleId);

    int deleteMenus(@Param("userId") long userId);

    int insertMenu(@Param("userId") long userId, @Param("menuId") long menuId);

    int deactivate(@Param("id") long id);

    /** 仍处于启用状态、拥有「管理员」角色的账号数量。 */
    long countEnabledAdmins();

    /** 校验角色都存在且启用。 */
    List<Long> selectEnabledRoleIds(@Param("ids") List<Long> ids);

    long selectLastInsertId();
}