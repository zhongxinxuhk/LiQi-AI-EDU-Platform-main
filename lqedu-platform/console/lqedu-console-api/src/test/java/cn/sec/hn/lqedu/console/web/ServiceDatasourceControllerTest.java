package cn.sec.hn.lqedu.console.web;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import cn.sec.hn.lqedu.console.security.SecretCodec;
import cn.sec.hn.lqedu.console.service.ServiceDatasourceService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * IAM 数据源自检与运行期查询契约测试：覆盖正常返回、HTTP 异常及 IAM 未启动/不可达场景。
 */
@SpringBootTest(properties = {
        "lqedu.middleware.verify-on-startup=false",
        "lqedu.console.auth.admin-username=test-admin",
        "lqedu.console.auth.admin-password=test-admin",
        "lqedu.tasks.dispatch-enabled=false",
        "lqedu.registry.enabled=false"
})
@AutoConfigureMockMvc(addFilters = false)
class ServiceDatasourceControllerTest {

    private static int closedPort;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        Path database = Files.createTempFile("lqedu-ds-selfcheck-", ".db");
        registry.add("spring.datasource.url",
                () -> "jdbc:sqlite:" + database + "?journal_mode=WAL&foreign_keys=on");
        registry.add("lqedu.iam.admin-url", () -> "http://127.0.0.1:" + closedPort);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private SecretCodec secrets;

    @Autowired
    private AuditService audit;

    @Test
    void selfCheckReturnsStructuredFailureWhenIamIsUnreachable() throws Exception {
        mockMvc.perform(post("/api/v1/services/iam/datasources/self-check"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(false))
                .andExpect(jsonPath("$.latencyMs").isNumber())
                .andExpect(jsonPath("$.message").value(containsString("无法连接 IAM 服务")))
                .andExpect(jsonPath("$.message").value(containsString("127.0.0.1:" + closedPort)));
    }

    @Test
    void runtimeReturns503WithClearMessageWhenIamIsUnreachable() throws Exception {
        mockMvc.perform(get("/api/v1/services/iam/datasources/runtime"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value(containsString("无法连接 IAM 服务")))
                .andExpect(jsonPath("$.message").value(containsString("127.0.0.1:" + closedPort)));
    }

    @Test
    void selfCheckAndRuntimeForwardSuccessAndHandleHttpErrors() throws Exception {
        AtomicInteger responseStatus = new AtomicInteger(200);
        AtomicReference<String> responseBody = new AtomicReference<>("{}");
        AtomicReference<String> authorization = new AtomicReference<>();

        HttpServer iamStub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        iamStub.createContext("/api/admin/iam/datasources", exchange -> {
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] bytes = responseBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(responseStatus.get(), bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        iamStub.start();
        try {
            String stubUrl = "http://127.0.0.1:" + iamStub.getAddress().getPort();
            ServiceDatasourceService.ServiceDatasourceClient client =
                    new ServiceDatasourceService.ServiceDatasourceClient(stubUrl, "iam-admin", "iam-secret");
            ServiceDatasourceService service = new ServiceDatasourceService(jdbc, secrets, audit, client);

            responseStatus.set(200);
            responseBody.set("{\"ok\":true,\"activeRole\":\"PRIMARY\",\"userCount\":12,\"latencyMs\":7}");
            Map<String, Object> ok = service.selfCheck("iam");
            assertThat(ok.get("ok")).isEqualTo(true);
            assertThat(ok.get("activeRole")).isEqualTo("PRIMARY");
            assertThat(ok.get("userCount")).isEqualTo(12);

            String expectedAuth = "Basic " + Base64.getEncoder().encodeToString(
                    "iam-admin:iam-secret".getBytes(StandardCharsets.UTF_8));
            assertThat(authorization.get()).isEqualTo(expectedAuth);

            responseStatus.set(401);
            responseBody.set("{\"message\":\"Unauthorized\"}");
            Map<String, Object> unauthorized = service.selfCheck("iam");
            assertThat(unauthorized.get("ok")).isEqualTo(false);
            assertThat(String.valueOf(unauthorized.get("message"))).contains("认证失败").contains("HTTP 401");

            assertThatThrownBy(() -> service.runtime("iam"))
                    .isInstanceOf(ApiException.class)
                    .satisfies(ex -> {
                        ApiException apiEx = (ApiException) ex;
                        assertThat(apiEx.status()).isEqualTo(HttpStatus.BAD_GATEWAY);
                        assertThat(apiEx.getMessage()).contains("认证失败");
                    });

            responseStatus.set(500);
            responseBody.set("internal boom");
            Map<String, Object> serverError = service.selfCheck("iam");
            assertThat(serverError.get("ok")).isEqualTo(false);
            assertThat(String.valueOf(serverError.get("message"))).contains("HTTP 500").contains("internal boom");
        } finally {
            iamStub.stop(0);
        }
    }
}
