package com.salarytracker.identity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Set;

@Service
public class JwtService {
    private static final Set<String> KNOWN_PLACEHOLDER_SECRETS = Set.of(
            "salary-tracker-phase0-change-this-secret-at-least-32-bytes",
            "please-change-this-jwt-secret-in-production",
            "salary-tracker-dev-secret-key-change-me",
            "local-development-secret-change-me-32-bytes"
    );

    private final ObjectMapper objectMapper;
    private final byte[] secret;
    private final long accessTtlSeconds;

    public JwtService(ObjectMapper objectMapper, String secret, long accessTtlSeconds) {
        this(objectMapper, secret, accessTtlSeconds, false);
    }

    @Autowired
    public JwtService(ObjectMapper objectMapper,
                      @Value("${app.jwt.secret}") String secret,
                      @Value("${app.jwt.access-ttl:7200}") long accessTtlSeconds,
                      @Value("${app.security.strict-secrets:false}") boolean strictSecrets) {
        this.objectMapper = objectMapper;
        String value = secret == null ? "" : secret.trim();
        this.secret = value.getBytes(StandardCharsets.UTF_8);
        if (this.secret.length < 32) {
            throw new IllegalArgumentException("JWT secret 至少需要 32 字节");
        }
        if (strictSecrets && KNOWN_PLACEHOLDER_SECRETS.contains(value)) {
            throw new IllegalStateException("生产环境禁止使用默认占位 JWT_SECRET，请配置强随机密钥");
        }
        this.accessTtlSeconds = accessTtlSeconds;
    }

    public String createAccessToken(CurrentUser user) {
        long now = Instant.now().getEpochSecond();
        JwtClaims claims = new JwtClaims(user.id(), user.username(), user.nickname(), user.authorities(),
                now, now + accessTtlSeconds);
        String header = Base64.getUrlEncoder().withoutPadding().encodeToString(
                json(new JwtHeader("HS256", "JWT")).getBytes(StandardCharsets.UTF_8));
        String payload = Base64.getUrlEncoder().withoutPadding().encodeToString(json(claims).getBytes(StandardCharsets.UTF_8));
        return header + "." + payload + "." + signature(header, payload);
    }

    public CurrentUser parse(String token) {
        try {
            String[] parts = token.split("\\.");
            if (parts.length != 3 || !MessageDigest.isEqual(signature(parts[0], parts[1]).getBytes(StandardCharsets.US_ASCII), parts[2].getBytes(StandardCharsets.US_ASCII))) {
                return null;
            }
            JsonNode payload = objectMapper.readTree(new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8));
            if (payload.path("exp").asLong(0) <= Instant.now().getEpochSecond()) return null;
            Set<String> authorities = new java.util.HashSet<>();
            payload.path("authorities").forEach(node -> authorities.add(node.asText()));
            return new CurrentUser(payload.path("sub").asLong(), payload.path("username").asText(), payload.path("nickname").asText(""), authorities);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String signature(String encodedHeader, String encodedPayload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            String input = encodedHeader + "." + encodedPayload;
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(input.getBytes(StandardCharsets.US_ASCII)));
        } catch (Exception exception) {
            throw new IllegalStateException("无法签发 token", exception);
        }
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception exception) {
            throw new IllegalStateException("无法编码 token", exception);
        }
    }

    private record JwtHeader(String alg, String typ) {
    }

    private record JwtClaims(long sub, String username, String nickname, Set<String> authorities,
                             long iat, long exp) {
    }
}
