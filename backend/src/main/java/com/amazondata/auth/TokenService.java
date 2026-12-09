package com.amazondata.auth;

import com.amazondata.config.AuthProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

/**
 * 无状态令牌：base64url(payload JSON) + "." + base64url(HMAC-SHA256)。
 * payload 含用户主键、用户名与过期时间，不保存服务端会话。
 */
@Component
public class TokenService {

    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    private final AuthProperties properties;
    private final ObjectMapper objectMapper;

    public TokenService(AuthProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public String issue(long userId, String username) {
        Payload payload = new Payload(userId, username, expiresAt());
        try {
            String body = ENCODER.encodeToString(objectMapper.writeValueAsBytes(payload));
            return body + "." + ENCODER.encodeToString(sign(body));
        } catch (Exception ex) {
            throw new IllegalStateException("签发令牌失败", ex);
        }
    }

    public long expiresAt() {
        int ttlHours = properties.ttlHours() > 0 ? properties.ttlHours() : 12;
        return Instant.now().plusSeconds(ttlHours * 3600L).getEpochSecond();
    }

    /** 校验签名与过期时间，失败返回空。 */
    public Optional<Payload> parse(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        int separator = token.indexOf('.');
        if (separator <= 0 || separator == token.length() - 1) {
            return Optional.empty();
        }
        String body = token.substring(0, separator);
        String signaturePart = token.substring(separator + 1);
        try {
            byte[] provided = DECODER.decode(signaturePart);
            if (!MessageDigest.isEqual(provided, sign(body))) {
                return Optional.empty();
            }
            Payload payload = objectMapper.readValue(DECODER.decode(body), Payload.class);
            if (payload.exp() == null || payload.exp() < Instant.now().getEpochSecond()) {
                return Optional.empty();
            }
            return Optional.of(payload);
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    private byte[] sign(String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(
                    properties.secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return mac.doFinal(body.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException("令牌签名失败", ex);
        }
    }

    public record Payload(Long uid, String username, Long exp) {
    }
}