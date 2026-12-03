package cn.sec.hn.lqedu.console.security;

import cn.sec.hn.lqedu.common.error.ApiException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 底座管理员认证：首次启动播种 admin，登录校验 SM3 口令，签发 HS256 会话令牌。
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    public record LoginResult(String token, String username, List<String> roles, long expiresAt) {
    }

    private final JdbcTemplate jdbc;
    private final CryptoSupport crypto;
    private final ObjectMapper mapper = new ObjectMapper();

    private final String adminUsername;
    private final String adminPassword;
    private final byte[] sessionSecret;
    private final Duration sessionTtl;
    private final int maxFailures;
    private final int lockMinutes;

    public AuthService(
            JdbcTemplate jdbc,
            CryptoSupport crypto,
            @Value("${lqedu.console.auth.admin-username}") String adminUsername,
            @Value("${lqedu.console.auth.admin-password}") String adminPassword,
            @Value("${lqedu.console.auth.session-secret}") String sessionSecret,
            @Value("${lqedu.console.auth.session-ttl}") Duration sessionTtl,
            @Value("${lqedu.console.auth.max-failures}") int maxFailures,
            @Value("${lqedu.console.auth.lock-minutes}") int lockMinutes) {
        this.jdbc = jdbc;
        this.crypto = crypto;
        this.adminUsername = adminUsername;
        this.adminPassword = adminPassword;
        this.sessionSecret = sessionSecret.getBytes(StandardCharsets.UTF_8);
        this.sessionTtl = sessionTtl;
        this.maxFailures = maxFailures;
        this.lockMinutes = lockMinutes;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void bootstrapAdmin() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM sys_admin", Integer.class);
        if (count != null && count > 0) {
            return;
        }
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO sys_admin(id, username, password_hash, enabled,
                                      failed_count, created_at, updated_at, version)
                VALUES (?, ?, ?, 1, 0, datetime('now'), datetime('now'), 0)
                """, id, adminUsername, crypto.hashPassword(adminPassword));
        jdbc.update("INSERT INTO sys_admin_role(admin_id, role) VALUES (?, 'ADMIN')", id);
        log.info("底座管理员已初始化：{}（请尽快轮换默认口令）", adminUsername);
    }

    public String publicKeyHex() {
        return crypto.publicKeyHex();
    }

    public LoginResult login(String username, String passwordCipher) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT *, (locked_until IS NOT NULL AND locked_until > datetime('now')) AS locked_now
                FROM sys_admin WHERE username = ?
                """, username);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "用户名或密码错误");
        }
        Map<String, Object> admin = rows.get(0);
        if (Long.valueOf(1L).equals(asLong(admin.get("locked_now")))
                || Integer.valueOf(0).equals(asInt(admin.get("enabled")))) {
            if (Long.valueOf(1L).equals(asLong(admin.get("locked_now")))) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "登录失败次数超限，请稍后再试");
            }
            throw new ApiException(HttpStatus.UNAUTHORIZED, "账号已停用");
        }

        String plain;
        try {
            plain = crypto.decryptPassword(passwordCipher);
        } catch (RuntimeException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "登录请求无效，请刷新页面后重试");
        }
        if (!crypto.verifyPassword(plain, (String) admin.get("password_hash"))) {
            recordFailure(admin);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "用户名或密码错误");
        }

        jdbc.update("UPDATE sys_admin SET failed_count = 0, locked_until = NULL, updated_at = datetime('now') WHERE id = ?",
                admin.get("id"));
        List<String> roles = jdbc.queryForList(
                "SELECT role FROM sys_admin_role WHERE admin_id = ?", String.class, admin.get("id"));
        long expiresAt = Instant.now().plus(sessionTtl).getEpochSecond();
        String token = issue(String.valueOf(admin.get("username")), roles, expiresAt);
        return new LoginResult(token, String.valueOf(admin.get("username")), roles, expiresAt);
    }

    public Map<String, Object> me(String token) {
        Map<String, Object> claims = verify(token);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", claims.get("sub"));
        body.put("roles", claims.get("roles"));
        body.put("expiresAt", claims.get("exp"));
        return body;
    }

    public boolean isValid(String token) {
        try {
            verify(token);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    public String subject(String token) {
        return String.valueOf(verify(token).get("sub"));
    }

    public List<String> roles(String token) {
        Object raw = verify(token).get("roles");
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        return list.stream()
                .filter(role -> role != null && !String.valueOf(role).isBlank())
                .map(String::valueOf)
                .toList();
    }

    private void recordFailure(Map<String, Object> admin) {
        int failed = asInt(admin.get("failed_count")) + 1;
        if (failed >= maxFailures) {
            jdbc.update("UPDATE sys_admin SET failed_count = ?, locked_until = datetime('now', ?) WHERE id = ?",
                    failed, "+" + lockMinutes + " minutes", admin.get("id"));
        } else {
            jdbc.update("UPDATE sys_admin SET failed_count = ? WHERE id = ?", failed, admin.get("id"));
        }
    }

    private String issue(String subject, List<String> roles, long expiresAt) {
        try {
            Map<String, Object> header = Map.of("alg", "HS256", "typ", "JWT");
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("sub", subject);
            payload.put("roles", roles);
            payload.put("iat", Instant.now().getEpochSecond());
            payload.put("exp", expiresAt);
            String head = b64(mapper.writeValueAsBytes(header));
            String body = b64(mapper.writeValueAsBytes(payload));
            String signature = b64(hmac(head + "." + body));
            return head + "." + body + "." + signature;
        } catch (Exception e) {
            throw new IllegalStateException("签发会话失败", e);
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> verify(String token) {
        String[] parts = token == null ? new String[0] : token.split("\\.");
        if (parts.length != 3) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "登录状态无效");
        }
        byte[] expected = hmac(parts[0] + "." + parts[1]);
        byte[] actual = Base64.getUrlDecoder().decode(parts[2]);
        if (!java.security.MessageDigest.isEqual(expected, actual)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "登录状态无效");
        }
        try {
            Map<String, Object> payload = mapper.readValue(Base64.getUrlDecoder().decode(parts[1]), Map.class);
            long exp = ((Number) payload.get("exp")).longValue();
            if (Instant.now().getEpochSecond() >= exp) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "登录已过期，请重新登录");
            }
            return payload;
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "登录状态无效");
        }
    }

    private byte[] hmac(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(sessionSecret, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("会话签名失败", e);
        }
    }

    private String b64(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private Long asLong(Object value) {
        return value instanceof Number number ? number.longValue() : null;
    }

    private Integer asInt(Object value) {
        return value instanceof Number number ? number.intValue() : 0;
    }
}