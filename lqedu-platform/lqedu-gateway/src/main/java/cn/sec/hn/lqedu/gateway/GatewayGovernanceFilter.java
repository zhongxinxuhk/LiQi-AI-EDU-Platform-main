package cn.sec.hn.lqedu.gateway;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 网关治理过滤器（TD §4.1 / ACR-30 / ACR-31）：
 * 1) 注入/透传 W3C traceparent 与 X-Request-Id；
 * 2) 按客户端 + 路由前缀执行滑动窗口限流（超限返回 429）；
 * 3) 可选 HS256 JWT 校验并透传 X-LQEdu-User-Id / X-LQEdu-Roles。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 5)
public class GatewayGovernanceFilter extends OncePerRequestFilter {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Set<String> PUBLIC_PREFIXES = Set.of(
            "/actuator", "/api/auth/", "/api/gateway/", "/api/v1/auth/", "/api/v1/ping");

    private final ObjectMapper json = new ObjectMapper();
    private final boolean rateLimitEnabled;
    private final int requestsPerMinute;
    private final boolean authEnforce;
    private final byte[] jwtSecret;
    private final GatewayTokenVersionGuard tokenVersionGuard;
    private final GatewayRateLimiter rateLimiter;
    private final Map<String, WindowCounter> counters = new ConcurrentHashMap<>();

    public GatewayGovernanceFilter(
            boolean rateLimitEnabled,
            int requestsPerMinute,
            boolean authEnforce,
            String jwtSecret) {
        this(rateLimitEnabled, requestsPerMinute, authEnforce, jwtSecret, null, null);
    }

    public GatewayGovernanceFilter(
            boolean rateLimitEnabled,
            int requestsPerMinute,
            boolean authEnforce,
            String jwtSecret,
            GatewayTokenVersionGuard tokenVersionGuard) {
        this(rateLimitEnabled, requestsPerMinute, authEnforce, jwtSecret, tokenVersionGuard, null);
    }

    @Autowired
    public GatewayGovernanceFilter(
            @Value("${lqedu.gateway.rate-limit.enabled:true}") boolean rateLimitEnabled,
            @Value("${lqedu.gateway.rate-limit.requests-per-minute:600}") int requestsPerMinute,
            @Value("${lqedu.gateway.auth.enforce:false}") boolean authEnforce,
            @Value("${lqedu.gateway.auth.jwt-secret:lqedu-gateway-dev-jwt-secret-change-in-prod}") String jwtSecret,
            GatewayTokenVersionGuard tokenVersionGuard,
            GatewayRateLimiter rateLimiter) {
        this.rateLimitEnabled = rateLimitEnabled;
        this.requestsPerMinute = Math.max(1, requestsPerMinute);
        this.authEnforce = authEnforce;
        this.jwtSecret = jwtSecret.getBytes(StandardCharsets.UTF_8);
        this.tokenVersionGuard = tokenVersionGuard;
        this.rateLimiter = rateLimiter;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String path = request.getRequestURI();
        String requestId = headerOrDefault(request, "X-Request-Id", UUID.randomUUID().toString());
        String traceparent = headerOrDefault(request, "traceparent", generateTraceparent());
        response.setHeader("X-Request-Id", requestId);
        response.setHeader("traceparent", traceparent);

        if (rateLimitEnabled && !path.startsWith("/actuator")) {
            String key = clientKey(request) + ":" + routeBucket(path);
            if (!tryAcquire(key)) {
                writeJsonError(response, 429, "SYS-1012", "请求过于频繁，已触发网关限流");
                return;
            }
        }

        Map<String, String> extraHeaders = new LinkedHashMap<>();
        extraHeaders.put("X-Request-Id", requestId);
        extraHeaders.put("traceparent", traceparent);

        String authHeader = request.getHeader("Authorization");
        boolean hasBearer = authHeader != null && authHeader.startsWith("Bearer ");
        if (hasBearer || (authEnforce && !isPublicPath(path))) {
            if (!hasBearer) {
                writeJsonError(response, 401, "SYS-1001", "缺少有效 Bearer 鉴权令牌");
                return;
            }
            try {
                Map<String, Object> claims = verifyJwt(authHeader.substring(7).trim());
                String userId = String.valueOf(claims.getOrDefault("sub", ""));
                Integer tv = claims.get("tv") instanceof Number n ? n.intValue() : null;
                if (tokenVersionGuard != null) {
                    GatewayTokenVersionGuard.ValidationResult tvResult = tokenVersionGuard.verify(userId, tv);
                    if (!tvResult.valid()) {
                        writeJsonError(response, 401, "SYS-1002", tvResult.reason());
                        return;
                    }
                }
                extraHeaders.put("X-LQEdu-User-Id", userId);
                Object singleRole = claims.get("role");
                if (singleRole != null) {
                    extraHeaders.put("X-LQEdu-Role", String.valueOf(singleRole));
                }
                Object orgId = claims.get("orgId");
                if (orgId != null) {
                    extraHeaders.put("X-LQEdu-Org-Id", String.valueOf(orgId));
                }
                if (tv != null) {
                    extraHeaders.put("X-LQEdu-Token-Version", String.valueOf(tv));
                }
                Object roles = claims.get("roles");
                if (roles instanceof List<?> list) {
                    extraHeaders.put("X-LQEdu-Roles", String.join(",",
                            list.stream().map(String::valueOf).toList()));
                }
                if (isComputeAdminOnlyPath(path) && isStudentOnlyPrincipal(singleRole, roles)) {
                    writeJsonError(response, 403, "SYS-1003", "学生账号无权直接操控底层算力调度与供给接口，请通过实训实验入口访问");
                    return;
                }
            } catch (IllegalArgumentException ex) {
                writeJsonError(response, 401, "SYS-1001", ex.getMessage());
                return;
            }
        }

        chain.doFilter(new HeaderInjectingRequest(request, extraHeaders), response);
    }

    @SuppressWarnings("unchecked")
    Map<String, Object> verifyJwt(String token) {
        String[] parts = token == null ? new String[0] : token.split("\\.");
        if (parts.length != 3) {
            throw new IllegalArgumentException("JWT 格式无效");
        }
        byte[] expected = hmac(parts[0] + "." + parts[1]);
        byte[] actual;
        try {
            actual = Base64.getUrlDecoder().decode(parts[2]);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("JWT 签名编码无效");
        }
        if (!MessageDigest.isEqual(expected, actual)) {
            throw new IllegalArgumentException("JWT 签名校验失败");
        }
        try {
            Map<String, Object> payload = json.readValue(
                    Base64.getUrlDecoder().decode(parts[1]), Map.class);
            Object expObj = payload.get("exp");
            if (expObj instanceof Number n && Instant.now().getEpochSecond() >= n.longValue()) {
                throw new IllegalArgumentException("JWT 令牌已过期");
            }
            return payload;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("JWT 载荷解析失败");
        }
    }

    private byte[] hmac(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(jwtSecret, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC 初始化失败", e);
        }
    }

    private boolean tryAcquire(String key) {
        if (rateLimiter != null) {
            return rateLimiter.tryAcquire(key, requestsPerMinute);
        }
        long minute = Instant.now().getEpochSecond() / 60;
        WindowCounter counter = counters.compute(key, (k, existing) -> {
            if (existing == null || existing.minute != minute) {
                return new WindowCounter(minute);
            }
            return existing;
        });
        return counter.count.incrementAndGet() <= requestsPerMinute;
    }

    private boolean isPublicPath(String path) {
        for (String prefix : PUBLIC_PREFIXES) {
            if (path.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private boolean isComputeAdminOnlyPath(String path) {
        return path.startsWith("/api/scheduler/") || path.startsWith("/api/provisioner/");
    }

    private boolean isStudentOnlyPrincipal(Object singleRole, Object roles) {
        if (singleRole != null) {
            return "STUDENT".equalsIgnoreCase(String.valueOf(singleRole).trim());
        }
        if (roles instanceof List<?> list && !list.isEmpty()) {
            boolean hasPrivileged = list.stream().map(String::valueOf)
                    .anyMatch(r -> r.equalsIgnoreCase("admin")
                            || r.equalsIgnoreCase("teacher")
                            || r.equalsIgnoreCase("ORG_OWNER")
                            || r.equalsIgnoreCase("ORG_ADMIN")
                            || r.equalsIgnoreCase("TEACHER"));
            boolean hasStudent = list.stream().map(String::valueOf)
                    .anyMatch(r -> r.equalsIgnoreCase("student"));
            return hasStudent && !hasPrivileged;
        }
        return false;
    }

    private String routeBucket(String path) {
        String[] segs = path.split("/");
        if (segs.length >= 3) {
            return "/" + segs[1] + "/" + segs[2];
        }
        return path;
    }

    private String clientKey(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
    }

    private String headerOrDefault(HttpServletRequest request, String name, String fallback) {
        String val = request.getHeader(name);
        return (val == null || val.isBlank()) ? fallback : val.trim();
    }

    private String generateTraceparent() {
        byte[] traceId = new byte[16];
        byte[] spanId = new byte[8];
        RANDOM.nextBytes(traceId);
        RANDOM.nextBytes(spanId);
        return "00-" + HexFormat.of().formatHex(traceId) + "-" + HexFormat.of().formatHex(spanId) + "-01";
    }

    private void writeJsonError(HttpServletResponse response, int status, String code, String msg)
            throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":\"" + code + "\",\"message\":\"" + msg + "\"}");
    }

    private static final class WindowCounter {
        final long minute;
        final AtomicInteger count = new AtomicInteger(0);

        WindowCounter(long minute) {
            this.minute = minute;
        }
    }

    private static final class HeaderInjectingRequest extends HttpServletRequestWrapper {
        private final Map<String, String> injected;

        HeaderInjectingRequest(HttpServletRequest request, Map<String, String> injected) {
            super(request);
            this.injected = injected;
        }

        @Override
        public String getHeader(String name) {
            for (Map.Entry<String, String> e : injected.entrySet()) {
                if (e.getKey().equalsIgnoreCase(name)) {
                    return e.getValue();
                }
            }
            return super.getHeader(name);
        }

        @Override
        public Enumeration<String> getHeaders(String name) {
            for (Map.Entry<String, String> e : injected.entrySet()) {
                if (e.getKey().equalsIgnoreCase(name)) {
                    return Collections.enumeration(List.of(e.getValue()));
                }
            }
            return super.getHeaders(name);
        }

        @Override
        public Enumeration<String> getHeaderNames() {
            List<String> names = Collections.list(super.getHeaderNames());
            for (String key : injected.keySet()) {
                if (names.stream().noneMatch(n -> n.equalsIgnoreCase(key))) {
                    names.add(key);
                }
            }
            return Collections.enumeration(names);
        }
    }
}
