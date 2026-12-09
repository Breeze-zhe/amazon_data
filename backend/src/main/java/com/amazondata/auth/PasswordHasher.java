package com.amazondata.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * 密码哈希：与 amz_user.password 字段约定一致（SHA-256 十六进制小写）。
 *
 * <p>注意：这是旧表结构沿用的无盐 SHA-256，强度弱于 BCrypt/Argon2。
 * 若后续可改表，建议迁移到带盐的强哈希。</p>
 */
public final class PasswordHasher {

    private PasswordHasher() {
    }

    public static String sha256Hex(String raw) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 不可用", ex);
        }
    }

    public static boolean matches(String raw, String storedHash) {
        if (raw == null || storedHash == null) {
            return false;
        }
        String expected = storedHash.trim().toLowerCase();
        return MessageDigest.isEqual(
                sha256Hex(raw).getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8));
    }
}