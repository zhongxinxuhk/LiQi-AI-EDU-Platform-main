package cn.sec.hn.lqedu.gateway;

import cn.sec.hn.lqedu.common.cache.CacheKeyStandard;
import cn.sec.hn.lqedu.common.cache.LqeduRedisClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 网关令牌版本（token_version）实时吊销守卫（LQEDU-STD-MW-001）：
 * 采用 L1 本地短缓存 + L2 Redis 共享缓存（lqedu:iam:tv:{userId}）双层架构，
 * 保障多副本网关集群下账号冻结、角色提权或域主转让后全网毫秒级一致踢下线。
 */
@Component
public class GatewayTokenVersionGuard {

    public record TokenVersionState(String status, int tokenVersion, String role, String organizationId, long cachedAtMillis) {}

    public record ValidationResult(boolean valid, String reason) {
        public static ValidationResult ok() {
            return new ValidationResult(true, null);
        }

        public static ValidationResult rejected(String reason) {
            return new ValidationResult(false, reason);
        }
    }

    private final boolean enabled;
    private final long cacheTtlMillis;
    private final RestClient restClient;
    private final LqeduRedisClient redisClient;
    private final ObjectMapper json = new ObjectMapper();
    private final Map<String, TokenVersionState> cache = new ConcurrentHashMap<>();

    public GatewayTokenVersionGuard(boolean enabled, long cacheTtlMillis, String iamBaseUrl) {
        this(enabled, cacheTtlMillis, iamBaseUrl, null);
    }

    @Autowired
    public GatewayTokenVersionGuard(
            @Value("${lqedu.gateway.auth.token-version-check:false}") boolean enabled,
            @Value("${lqedu.gateway.auth.token-version-cache-ms:5000}") long cacheTtlMillis,
            @Value("${LQEDU_IAM_URI:http://127.0.0.1:8081}") String iamBaseUrl,
            LqeduRedisClient redisClient
    ) {
        this.enabled = enabled;
        this.cacheTtlMillis = Math.max(500L, cacheTtlMillis);
        this.restClient = RestClient.builder().baseUrl(iamBaseUrl).build();
        this.redisClient = redisClient;
    }

    public ValidationResult verify(String userId, Integer jwtTokenVersion) {
        if (!enabled || userId == null || userId.isBlank() || jwtTokenVersion == null) {
            return ValidationResult.ok();
        }
        TokenVersionState state = getOrFetch(userId);
        if (state == null) {
            return ValidationResult.ok();
        }
        if (!"ACTIVE".equalsIgnoreCase(state.status())) {
            return ValidationResult.rejected("账号已被冻结或不可用，会话已失效。");
        }
        if (jwtTokenVersion < state.tokenVersion()) {
            return ValidationResult.rejected("账号角色或权限已变更，旧会话已自动失效，请重新登录。");
        }
        return ValidationResult.ok();
    }

    public void evict(String userId) {
        if (userId != null) {
            cache.remove(userId);
            if (redisClient != null && redisClient.isEnabled()) {
                redisClient.delete(CacheKeyStandard.iamTokenVersion(userId));
            }
        }
    }

    TokenVersionState getOrFetch(String userId) {
        long now = Instant.now().toEpochMilli();
        String redisKey = CacheKeyStandard.iamTokenVersion(userId);

        // L2 Redis 共享缓存优先核对（若 IAM 已 DEL 该 Key，立即穿透刷新，避免多副本 L1 脏读）
        if (redisClient != null && redisClient.isEnabled()) {
            Optional<String> fromRedis = redisClient.get(redisKey);
            if (fromRedis.isPresent()) {
                TokenVersionState parsed = parseState(fromRedis.get(), now);
                if (parsed != null) {
                    cache.put(userId, parsed);
                    return parsed;
                }
            }
        } else {
            TokenVersionState existing = cache.get(userId);
            if (existing != null && (now - existing.cachedAtMillis()) < cacheTtlMillis) {
                return existing;
            }
        }

        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> body = restClient.get()
                    .uri("/internal/iam/users/{userId}/token-version", userId)
                    .retrieve()
                    .body(Map.class);
            if (body == null) {
                return null;
            }
            String status = String.valueOf(body.getOrDefault("status", "ACTIVE"));
            int tv = body.get("tokenVersion") instanceof Number n ? n.intValue() : 1;
            String role = body.get("role") == null ? null : String.valueOf(body.get("role"));
            String orgId = body.get("organizationId") == null ? null : String.valueOf(body.get("organizationId"));
            TokenVersionState fresh = new TokenVersionState(status, tv, role, orgId, now);
            cache.put(userId, fresh);
            if (redisClient != null && redisClient.isEnabled()) {
                try {
                    redisClient.setEx(redisKey, CacheKeyStandard.TTL_IAM_TOKEN_VERSION_SEC, json.writeValueAsString(fresh));
                } catch (Exception ignored) {
                }
            }
            return fresh;
        } catch (RuntimeException ignored) {
            return cache.get(userId);
        }
    }

    @SuppressWarnings("unchecked")
    private TokenVersionState parseState(String raw, long now) {
        try {
            Map<String, Object> m = json.readValue(raw, Map.class);
            String status = String.valueOf(m.getOrDefault("status", "ACTIVE"));
            int tv = m.get("tokenVersion") instanceof Number n ? n.intValue() : 1;
            String role = m.get("role") == null ? null : String.valueOf(m.get("role"));
            String orgId = m.get("organizationId") == null ? null : String.valueOf(m.get("organizationId"));
            return new TokenVersionState(status, tv, role, orgId, now);
        } catch (Exception ignored) {
            return null;
        }
    }
}
