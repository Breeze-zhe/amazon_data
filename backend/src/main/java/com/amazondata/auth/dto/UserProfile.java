package com.amazondata.auth.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Set;

/**
 * 登录用户信息（不含密码），登录与 /me 接口共用。
 */
public record UserProfile(long id,
                          String username,
                          @JsonProperty("real_name") String realName,
                          List<String> roles,
                          Set<String> permissions,
                          @JsonProperty("data_scope") DataScopeInfo dataScope) {
}