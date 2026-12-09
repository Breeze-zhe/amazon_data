package com.amazondata.auth.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 登录成功响应：令牌 + 过期时间 + 用户信息。
 */
public record AuthSession(String token,
                          @JsonProperty("expires_at") long expiresAt,
                          UserProfile user) {
}