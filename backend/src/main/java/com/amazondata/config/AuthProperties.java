package com.amazondata.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 登录令牌配置（application.yml 中 app.auth.*）。
 *
 * @param secret    HMAC 密钥，生产必须通过 AUTH_SECRET 环境变量覆盖
 * @param ttlHours  令牌有效期（小时）
 */
@ConfigurationProperties(prefix = "app.auth")
public record AuthProperties(@DefaultValue("amazon-data-dev-secret-change-me") String secret,
                             @DefaultValue("12") int ttlHours) {
}