package com.salarytracker.task;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Set;

/**
 * 应用层 AES-256-GCM 密文工具，用于保护静态落库的订阅令牌与推送通道密钥。
 * 密文统一带 {@code enc:v1:} 前缀；读取历史未加密明文时自动透传以保证平滑升级。
 */
@Component
public class TaskSecretCipher {
    private static final String PREFIX = "enc:v1:";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final Set<String> KNOWN_PLACEHOLDER_SECRETS = Set.of(
            "salary-tracker-phase0-change-this-secret-at-least-32-bytes",
            "please-change-this-jwt-secret-in-production",
            "salary-tracker-dev-secret-key-change-me",
            "local-development-secret-change-me-32-bytes"
    );

    private final SecretKeySpec keySpec;
    private final SecretKeySpec legacyKeySpec;
    private final SecureRandom random = new SecureRandom();

    public TaskSecretCipher(String secret) {
        this(secret, "", false);
    }

    public TaskSecretCipher(String secret, boolean strictSecrets) {
        this(secret, "", strictSecrets);
    }

    @Autowired
    public TaskSecretCipher(
            @Value("${app.security.secret-key:${app.jwt.secret:salary-tracker-dev-secret-key-change-me}}") String secret,
            @Value("${app.jwt.secret:}") String legacyJwtSecret,
            @Value("${app.security.strict-secrets:false}") boolean strictSecrets) {
        String resolved = secret == null || secret.isBlank()
                ? "salary-tracker-dev-secret-key-change-me" : secret.trim();
        if (strictSecrets && (resolved.length() < 32 || KNOWN_PLACEHOLDER_SECRETS.contains(resolved))) {
            throw new IllegalStateException("生产环境必须配置独立的强随机 APP_SECURITY_SECRET_KEY（至少 32 字节）");
        }
        this.keySpec = new SecretKeySpec(sha256(resolved), "AES");
        String legacy = legacyJwtSecret == null ? "" : legacyJwtSecret.trim();
        this.legacyKeySpec = (!legacy.isEmpty() && !legacy.equals(resolved))
                ? new SecretKeySpec(sha256(legacy), "AES")
                : null;
    }

    public String encrypt(String plaintext) {
        if (plaintext == null || plaintext.isEmpty()) return plaintext;
        if (plaintext.startsWith(PREFIX)) return plaintext;
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            ByteBuffer buffer = ByteBuffer.allocate(iv.length + encrypted.length);
            buffer.put(iv).put(encrypted);
            return PREFIX + Base64.getEncoder().encodeToString(buffer.array());
        } catch (Exception exception) {
            throw new IllegalStateException("敏感数据加密失败", exception);
        }
    }

    public String decrypt(String stored) {
        if (stored == null || stored.isEmpty() || !stored.startsWith(PREFIX)) return stored;
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            if (raw.length <= IV_BYTES) throw new IllegalStateException("密文格式无效");
        } catch (IllegalStateException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalStateException("敏感数据解密失败", exception);
        }
        byte[] iv = new byte[IV_BYTES];
        byte[] ciphertext = new byte[raw.length - IV_BYTES];
        System.arraycopy(raw, 0, iv, 0, IV_BYTES);
        System.arraycopy(raw, IV_BYTES, ciphertext, 0, ciphertext.length);
        try {
            return decryptWith(keySpec, iv, ciphertext);
        } catch (Exception primaryFailure) {
            // 平滑密钥轮换：当生产从 JWT_SECRET 迁移到独立 APP_SECURITY_SECRET_KEY 时，
            // 允许用旧 JWT_SECRET 只读解密历史密文，新写入一律使用主密钥加密。
            if (legacyKeySpec != null) {
                try {
                    return decryptWith(legacyKeySpec, iv, ciphertext);
                } catch (Exception ignored) {
                    // Fall through to throw primary failure context.
                }
            }
            throw new IllegalStateException("敏感数据解密失败", primaryFailure);
        }
    }

    private String decryptWith(SecretKeySpec spec, byte[] iv, byte[] ciphertext) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, spec, new GCMParameterSpec(TAG_BITS, iv));
        return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
    }

    public boolean isEncrypted(String value) {
        return value != null && value.startsWith(PREFIX);
    }

    private static byte[] sha256(String input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 不可用", exception);
        }
    }
}
