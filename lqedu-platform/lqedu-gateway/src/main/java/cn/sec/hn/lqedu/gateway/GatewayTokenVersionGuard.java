package cn.sec.hn.lqedu.gateway;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 网关令牌版本（token_version）实时吊销守卫：
 * 当账号冻结、角色提权切换或域主转让后，IAM 会递增 token_version；
 * 网关按短 TTL 缓存核验，若 JWT 中的 tv 落后于 IAM 最新版本或账号非 ACTIVE，立即拦截返回 401。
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
    private final Map<String, TokenVersionState> cache = new ConcurrentHashMap<>();

    public GatewayTokenVersionGuard(
            @Value("${lqedu.gateway.auth.token-version-check:false}") boolean enabled,
            @Value("${lqedu.gateway.auth.token-version-cache-ms:5000}") long cacheTtlMillis,
            @Value("${LQEDU_IAM_URI:http://127.0.0.1:8081}") String iamBaseUrl
    ) {
        this.enabled = enabled;
        this.cacheTtlMillis = Math.max(500L, cacheTtlMillis);
        this.restClient = RestClient.builder().baseUrl(iamBaseUrl).build();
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
        }
    }

    TokenVersionState getOrFetch(String userId) {
        long now = Instant.now().toEpochMilli();
        TokenVersionState existing = cache.get(userId);
        if (existing != null && (now - existing.cachedAtMillis()) < cacheTtlMillis) {
            return existing;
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
            return fresh;
        } catch (RuntimeException ignored) {
            return existing;
        }
    }
}
