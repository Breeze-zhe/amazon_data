package com.amazondata.auth.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 登录用户信息（不含密码），登录与 /me 接口共用。
 * menus 为 sys_menu / sys_user_menu 决定的可见菜单树（管理员为全部启用菜单）。
 */
public record UserProfile(long id,
                          String username,
                          @JsonProperty("real_name") String realName,
                          List<String> roles,
                          Set<String> permissions,
                          List<Map<String, Object>> menus,
                          @JsonProperty("data_scope") DataScopeInfo dataScope) {
}