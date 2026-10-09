package cn.sec.hn.lqedu.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 用户令牌签发 / 验证（P0-2 子束 1，HS256）。
 *
 * <p>密钥仅后端持有（{@code LQEDU_AUTH_JWT_SECRET}），BFF 只透传不验签。令牌载荷含
 * userId / username / roles / deviceId / typ(access|refresh) / iat / exp；access 短 TTL，
 * refresh 与会话期对齐。legacy 模式整体休眠（签发 / 验证一律拒绝调用）。
 *
 * <p>实现为 JDK 原生 HMAC + Base64URL + Jackson，不引入 JWT 三方库 —— 与既有
 * 「少依赖、可审计」的口径一致（前端侧 HS256 亦为自实现）。
 */
@Service
public class AuthTokenService {

    public static final String ISSUER = "lqedu-backend";
    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final String JWT_HEADER = "{\"alg\":\"HS256\",\"typ\":\"JWT\"}";
    private static final int MIN_SECRET_LENGTH = 32;
    /** 与 config/CredentialValidator 同口径：占位符形态的值一律拒绝，防「示例值直接上线」。 */
    private static final Pattern PLACEHOLDER_PATTERN =
            Pattern.compile("(?i)(replace[_-]?me|change[_-]?me|put[_-]|your[_-]|placeholder|example)");

    private final AuthMode mode;
    private final String secret;
    private final long accessTtlSeconds;
    private final long refreshTtlSeconds;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Autowired
    public AuthTokenService(
            @Value("${lqedu.auth.mode:legacy}") String mode,
            @Value("${lqedu.auth.jwt-secret:}") String secret,
            @Value("${lqedu.auth.access-ttl-seconds:1800}") long accessTtlSeconds,
            @Value("${lqedu.auth.refresh-ttl-seconds:604800}") long refreshTtlSeconds,
            ObjectMapper objectMapper
    ) {
        this(mode, secret, accessTtlSeconds, refreshTtlSeconds, objectMapper, Clock.systemUTC());
    }

    /** 测试用：注入固定时钟，验证过期判定与 iat / exp 计算。 */
    AuthTokenService(String mode, String secret, long accessTtlSeconds, long refreshTtlSeconds,
                     ObjectMapper objectMapper, Clock clock) {
        this.mode = AuthMode.from(mode);
        this.secret = secret == null ? "" : secret.trim();
        this.accessTtlSeconds = accessTtlSeconds;
        this.refreshTtlSeconds = refreshTtlSeconds;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /**
     * 启动期校验（快速失败）：dual / bearer 模式下密钥必填且不得短于 32 位；
     * legacy（默认）不需要密钥 —— 令牌能力整体休眠。
     */
    @PostConstruct
    void validateConfiguration() {
        if (enabled() && (secret.length() < MIN_SECRET_LENGTH || PLACEHOLDER_PATTERN.matcher(secret).find())) {
            throw new IllegalStateException("缺少必填凭据：LQEDU_AUTH_JWT_SECRET（lqedu.auth.jwt-secret），"
                    + "在 lqedu.auth.mode=" + mode + " 下长度不得少于 " + MIN_SECRET_LENGTH
                    + " 位且不得为占位值（.env.example 的 REPLACE_ME_ 形态），请通过环境变量注入随机值。");
        }
    }

    public AuthMode mode() {
        return mode;
    }

    public boolean enabled() {
        return mode != AuthMode.legacy;
    }

    /** 签发 access + refresh 令牌对（同一 iat，过期时间各自计算）。 */
    public AuthTokenPair issuePair(UUID userId, String username, List<String> roles, String deviceId) {
        requireEnabled();
        Instant issuedAt = clock.instant();
        String access = issue(new AuthTokenClaims(userId, username, roles, deviceId,
                AuthTokenType.access, issuedAt, issuedAt.plusSeconds(accessTtlSeconds)));
        String refresh = issue(new AuthTokenClaims(userId, username, roles, deviceId,
                AuthTokenType.refresh, issuedAt, issuedAt.plusSeconds(refreshTtlSeconds)));
        return new AuthTokenPair(access, refresh, accessTtlSeconds, refreshTtlSeconds);
    }

    /**
     * 验签并解析令牌；任何失败抛 {@link AuthTokenException}
     * （过期 → {@code TOKEN_EXPIRED}；其余 → {@code TOKEN_INVALID}）。
     *
     * <p>已知边界（子束 2/3 收口）：本版不查用户状态（冻结 / 吊销的服务端强制需落库支持），
     * 也不做 refresh 一次性轮换。
     */
    public AuthTokenClaims verify(String token) {
        requireEnabled();
        String[] parts = token == null ? new String[0] : token.split("\\.");
        if (parts.length != 3) {
            throw invalid();
        }
        byte[] expected;
        byte[] actual;
        try {
            expected = hmac(parts[0] + "." + parts[1]);
            actual = Base64.getUrlDecoder().decode(parts[2]);
        } catch (IllegalArgumentException exception) {
            throw invalid();
        }
        if (!MessageDigest.isEqual(expected, actual)) {
            throw invalid();
        }
        JsonNode payload;
        try {
            payload = objectMapper.readTree(Base64.getUrlDecoder().decode(parts[1]));
        } catch (Exception exception) {
            throw invalid();
        }
        if (!ISSUER.equals(payload.path("iss").asText())) {
            throw invalid();
        }
        AuthTokenType type = AuthTokenType.parse(payload.path("typ").asText());
        if (type == null) {
            throw invalid();
        }
        long expiresAt = payload.path("exp").asLong(0L);
        if (expiresAt <= clock.instant().getEpochSecond()) {
            throw new AuthTokenException(AuthTokenException.Reason.EXPIRED, "会话令牌已过期，请重新登录。");
        }
        UUID userId;
        try {
            userId = UUID.fromString(payload.path("sub").asText());
        } catch (IllegalArgumentException exception) {
            throw invalid();
        }
        String username = payload.path("username").asText("");
        List<String> roles = new ArrayList<>();
        JsonNode rolesNode = payload.path("roles");
        if (rolesNode.isArray()) {
            rolesNode.forEach(node -> roles.add(node.asText()));
        }
        if (roles.isEmpty()) {
            throw invalid();
        }
        JsonNode deviceNode = payload.get("deviceId");
        String deviceId = deviceNode == null || deviceNode.isNull() ? null : deviceNode.asText();
        return new AuthTokenClaims(userId, username.isEmpty() ? null : username, List.copyOf(roles), deviceId,
                type, Instant.ofEpochSecond(payload.path("iat").asLong(0L)), Instant.ofEpochSecond(expiresAt));
    }

    private String issue(AuthTokenClaims claims) {
        ObjectNode payload = objectMapper.createObjectNode();
        payload.put("iss", ISSUER);
        payload.put("sub", claims.userId().toString());
        if (claims.username() != null) {
            payload.put("username", claims.username());
        }
        ArrayNode roles = payload.putArray("roles");
        claims.roles().forEach(roles::add);
        if (claims.deviceId() != null) {
            payload.put("deviceId", claims.deviceId());
        }
        payload.put("typ", claims.type().name());
        payload.put("iat", claims.issuedAt().getEpochSecond());
        payload.put("exp", claims.expiresAt().getEpochSecond());
        String signingInput = base64Url(JWT_HEADER.getBytes(StandardCharsets.UTF_8)) + "."
                + base64Url(payload.toString().getBytes(StandardCharsets.UTF_8));
        return signingInput + "." + base64Url(hmac(signingInput));
    }

    private byte[] hmac(String signingInput) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            return mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8));
        } catch (Exception exception) {
            throw new IllegalStateException("HMAC 计算失败", exception);
        }
    }

    private static String base64Url(byte[] raw) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    private void requireEnabled() {
        if (!enabled()) {
            throw new IllegalStateException("令牌模式未启用（lqedu.auth.mode=legacy）。");
        }
    }

    private static AuthTokenException invalid() {
        return new AuthTokenException(AuthTokenException.Reason.INVALID, "会话令牌无效。");
    }
}
