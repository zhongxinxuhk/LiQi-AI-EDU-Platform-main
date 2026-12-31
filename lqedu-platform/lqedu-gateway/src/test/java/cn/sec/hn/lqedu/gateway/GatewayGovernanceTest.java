package cn.sec.hn.lqedu.gateway;

import cn.sec.hn.lqedu.LqeduGatewayApplication;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 网关治理与故障隔离集成测试（ACR-29 / ACR-30 / TD §4.1）：
 * 1) 未注册服务发布路由被 SYS-1010 拦截；注册后放行；
 * 2) HS256 JWT 验签、过期拦截与 X-LQEdu-User-Id / X-LQEdu-Roles / traceparent 透传；
 * 3) 滑动窗口限流超限返回 429 SYS-1012；
 * 4) ACR-29 故障隔离：IAM 上游宕机时，教务 academic 上游仍正常返回 200。
 */
@SpringBootTest(classes = LqeduGatewayApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "lqedu.gateway.auth.enforce=true",
                "lqedu.gateway.auth.jwt-secret=test-gateway-hmac-secret-2026",
                "lqedu.gateway.rate-limit.enabled=true",
                "lqedu.gateway.rate-limit.requests-per-minute=5",
                "spring.autoconfigure.exclude="
                        + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                        + "org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration,"
                        + "org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration,"
                        + "org.springframework.boot.security.autoconfigure.actuate.web.servlet."
                        + "ManagementWebSecurityAutoConfiguration,"
                        + "org.springframework.boot.security.autoconfigure.web.servlet."
                        + "ServletWebSecurityAutoConfiguration,"
                        + "org.springframework.boot.security.autoconfigure.web.servlet."
                        + "SecurityFilterAutoConfiguration"
        })
class GatewayGovernanceTest {

    private static final String SECRET = "test-gateway-hmac-secret-2026";
    private static final HttpServer HEALTHY_UPSTREAM = startUpstream();
    private final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void routeUpstreams(DynamicPropertyRegistry registry) {
        // academic 指向健康桩；iam-admin 指向不可达端口以验证 ACR-29 故障隔离
        registry.add("spring.cloud.gateway.server.webmvc.routes-map.academic.uri",
                () -> "http://127.0.0.1:" + HEALTHY_UPSTREAM.getAddress().getPort());
        registry.add("spring.cloud.gateway.server.webmvc.routes-map.iam-admin.uri",
                () -> "http://127.0.0.1:1");
    }

    @AfterAll
    static void tearDown() {
        HEALTHY_UPSTREAM.stop(0);
    }

    @Test
    @DisplayName("ACR-30：未注册服务发布路由返回 403 SYS-1010，注册后允许发布")
    void rejectsUnregisteredServiceRouteWithSys1010() throws Exception {
        String publishUnknown = """
                {"routeId":"evil-route","serviceCode":"shadow-service",
                 "pathPattern":"/api/shadow/**","targetUri":"http://127.0.0.1:9999"}
                """;
        HttpResponse<String> blocked = post("/api/gateway/routes/publish", publishUnknown, "10.0.1.1", null);
        assertThat(blocked.statusCode()).isEqualTo(403);
        assertThat(blocked.body()).contains("SYS-1010");

        HttpResponse<String> registered = post("/api/gateway/services/register",
                "{\"serviceCode\":\"ai-tutor\",\"name\":\"AI 助教服务\"}", "10.0.1.2", null);
        assertThat(registered.statusCode()).isEqualTo(201);

        HttpResponse<String> published = post("/api/gateway/routes/publish",
                """
                {"routeId":"ai-tutor-route","serviceCode":"ai-tutor",
                 "pathPattern":"/api/tutor/**","targetUri":"http://127.0.0.1:8099"}
                """,
                "10.0.1.3", null);
        assertThat(published.statusCode()).isEqualTo(201);
        assertThat(published.body()).contains("ai-tutor-route");
    }

    @Test
    @DisplayName("ACR-30：JWT 鉴权、身份头透传与 W3C traceparent 注入")
    void enforcesJwtAndPropagatesIdentityAndTraceHeaders() throws Exception {
        // 缺少 Token → 401
        HttpResponse<String> noToken = get("/api/admin/academic/classes", "10.0.2.1", null);
        assertThat(noToken.statusCode()).isEqualTo(401);
        assertThat(noToken.body()).contains("SYS-1001");

        // 过期 Token → 401
        String expired = signJwt("{\"sub\":\"u-expired\",\"roles\":[\"ADMIN\"],\"exp\":"
                + (Instant.now().getEpochSecond() - 60) + "}");
        HttpResponse<String> expRes = get("/api/admin/academic/classes", "10.0.2.2", expired);
        assertThat(expRes.statusCode()).isEqualTo(401);

        // 有效 Token → 200 且下游收到 X-LQEdu-User-Id / X-LQEdu-Roles / traceparent
        String valid = signJwt("{\"sub\":\"u-admin-1\",\"roles\":[\"ADMIN\",\"TEACHER\"],\"exp\":"
                + (Instant.now().getEpochSecond() + 3600) + "}");
        HttpResponse<String> ok = get("/api/admin/academic/classes", "10.0.2.3", valid);
        assertThat(ok.statusCode()).isEqualTo(200);
        assertThat(ok.headers().firstValue("traceparent")).isPresent();
        assertThat(ok.headers().firstValue("X-Request-Id")).isPresent();
        assertThat(ok.body()).contains("\"userId\":\"u-admin-1\"")
                .contains("\"roles\":\"ADMIN,TEACHER\"")
                .contains("\"traceparent\":\"00-");
    }

    @Test
    @DisplayName("滑动窗口限流超限返回 429 SYS-1012")
    void rateLimitsExcessiveRequestsWith429() throws Exception {
        String ip = "10.0.3.99";
        for (int i = 0; i < 5; i++) {
            HttpResponse<String> res = get("/api/gateway/services", ip, null);
            assertThat(res.statusCode()).isEqualTo(200);
        }
        HttpResponse<String> throttled = get("/api/gateway/services", ip, null);
        assertThat(throttled.statusCode()).isEqualTo(429);
        assertThat(throttled.body()).contains("SYS-1012");
    }

    @Test
    @DisplayName("ACR-29：IAM 服务故障隔离，不影响教务 Academic 路由正常服务")
    void isolatesDownstreamFaultBetweenServices() throws Exception {
        String token = signJwt("{\"sub\":\"u-iso-1\",\"roles\":[\"ADMIN\"],\"exp\":"
                + (Instant.now().getEpochSecond() + 3600) + "}");

        // iam-admin 指向不可达端口，应返回 5xx
        HttpResponse<String> iamDown = get("/api/admin/iam/users", "10.0.4.1", token);
        assertThat(iamDown.statusCode()).isGreaterThanOrEqualTo(500);

        // academic 上游健康，必须依然正常返回 200
        HttpResponse<String> academicHealthy = get("/api/admin/academic/classes", "10.0.4.2", token);
        assertThat(academicHealthy.statusCode()).isEqualTo(200);
        assertThat(academicHealthy.body()).contains("/api/admin/academic/classes");
    }

    private HttpResponse<String> get(String path, String clientIp, String bearerToken)
            throws IOException, InterruptedException {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("X-Forwarded-For", clientIp)
                .GET();
        if (bearerToken != null) {
            b.header("Authorization", "Bearer " + bearerToken);
        }
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String body, String clientIp, String bearerToken)
            throws IOException, InterruptedException {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Content-Type", "application/json")
                .header("X-Forwarded-For", clientIp)
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (bearerToken != null) {
            b.header("Authorization", "Bearer " + bearerToken);
        }
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String signJwt(String payloadJson) throws Exception {
        String header = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String payload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String sig = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(mac.doFinal((header + "." + payload).getBytes(StandardCharsets.UTF_8)));
        return header + "." + payload + "." + sig;
    }

    private static HttpServer startUpstream() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                String uid = exchange.getRequestHeaders().getFirst("X-LQEdu-User-Id");
                String roles = exchange.getRequestHeaders().getFirst("X-LQEdu-Roles");
                String tp = exchange.getRequestHeaders().getFirst("traceparent");
                String json = String.format(
                        "{\"path\":\"%s\",\"userId\":\"%s\",\"roles\":\"%s\",\"traceparent\":\"%s\"}",
                        exchange.getRequestURI().getPath(),
                        uid == null ? "" : uid,
                        roles == null ? "" : roles,
                        tp == null ? "" : tp);
                byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException("无法启动网关测试上游", e);
        }
    }
}
