package cn.sec.hn.lqedu.gateway;

import cn.sec.hn.lqedu.LqeduGatewayApplication;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.gateway.server.mvc.config.GatewayMvcProperties;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 网关本地路由快照 [TD-4.1 / ACR-24]。
 *
 * <p>上游桩服务与网关在同一测试 JVM 内启动，测试期间没有任何 console-api 实例；
 * 网关仍能加载路由并完成转发，证明启动与请求期都不依赖底座。
 */
@SpringBootTest(classes = LqeduGatewayApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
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
class GatewayRouteSnapshotTest {

    private static final HttpServer UPSTREAM = startUpstream();

    @LocalServerPort
    private int port;

    @Autowired
    private GatewayMvcProperties gatewayProperties;

    @DynamicPropertySource
    static void routeUpstream(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.gateway.server.webmvc.routes-map.iam-auth.uri",
                () -> "http://127.0.0.1:" + UPSTREAM.getAddress().getPort());
        registry.add("spring.cloud.gateway.server.webmvc.routes-map.scheduler.uri",
                () -> "http://127.0.0.1:" + UPSTREAM.getAddress().getPort());
        registry.add("spring.cloud.gateway.server.webmvc.routes-map.lab.uri",
                () -> "http://127.0.0.1:" + UPSTREAM.getAddress().getPort());
    }

    @AfterAll
    static void stopUpstream() {
        UPSTREAM.stop(0);
    }

    @Test
    @DisplayName("无 console-api 时按本地快照转发 IAM 路由")
    void forwardsWithLocalSnapshotWithoutConsoleApi() throws Exception {
        HttpResponse<String> response = get("/api/auth/health");

        assertThat(response.statusCode())
                .withFailMessage("status=%s headers=%s body=%s", response.statusCode(),
                        response.headers().map(), response.body())
                .isEqualTo(200);
        assertThat(response.headers().firstValue("X-Upstream")).contains("stub");
        assertThat(response.body()).contains("\"path\":\"/api/auth/health\"");
    }

    @Test
    @DisplayName("路由快照包含业务、计算与底座入口")
    void snapshotContainsExpectedRoutes() {
        assertThat(gatewayProperties.getRoutesMap()).containsOnlyKeys(
                "iam-auth", "iam-admin", "iam-org-domain", "academic", "audit", "ops", "lab",
                "workspaces", "provisioner-jobs", "scheduler", "console-legacy", "console");
    }

    @Test
    @DisplayName("无 lab 实例时按本地快照转发实验服务路由")
    void forwardsLabRouteWithLocalSnapshot() throws Exception {
        HttpResponse<String> response = get("/api/labs/templates");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("X-Upstream")).contains("stub");
        assertThat(response.body()).contains("\"path\":\"/api/labs/templates\"");
    }

    @Test
    @DisplayName("无 scheduler 实例时按本地快照转发调度路由")
    void forwardsSchedulerRouteWithoutSchedulerInstance() throws Exception {
        HttpResponse<String> response = get("/api/scheduler/queue/stats");

        assertThat(response.statusCode())
                .withFailMessage("status=%s headers=%s body=%s", response.statusCode(),
                        response.headers().map(), response.body())
                .isEqualTo(200);
        assertThat(response.headers().firstValue("X-Upstream")).contains("stub");
        assertThat(response.body()).contains("\"path\":\"/api/scheduler/queue/stats\"");
    }

    @Test
    @DisplayName("未登记路径直接 404，不落到任意上游")
    void unknownPathIsNotRouted() throws Exception {
        HttpResponse<String> response = get("/api/not-registered");
        assertThat(response.statusCode())
                .withFailMessage("status=%s headers=%s body=%s", response.statusCode(),
                        response.headers().map(), response.body())
                .isEqualTo(404);
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + port + path))
                .GET()
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static HttpServer startUpstream() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                byte[] body = ("{\"path\":\"" + exchange.getRequestURI().getPath() + "\"}")
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.getResponseHeaders().add("X-Upstream", "stub");
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream output = exchange.getResponseBody()) {
                    output.write(body);
                }
            });
            server.start();
            return server;
        } catch (IOException error) {
            throw new IllegalStateException("无法启动测试上游", error);
        }
    }
}
