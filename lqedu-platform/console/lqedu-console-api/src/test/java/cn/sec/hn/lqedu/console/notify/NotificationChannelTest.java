package cn.sec.hn.lqedu.console.notify;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 通知渠道（飞书 WebHook 与邮件服务）连通性测试契约验证。
 */
@SpringBootTest(properties = {
        "lqedu.middleware.verify-on-startup=false",
        "lqedu.console.auth.admin-username=test-admin",
        "lqedu.console.auth.admin-password=test-admin"
})
@AutoConfigureMockMvc(addFilters = false)
class NotificationChannelTest {

    private static Path database;
    private static final AtomicReference<String> LAST_WEBHOOK_BODY = new AtomicReference<>();
    private static final AtomicReference<String> NEXT_WEBHOOK_RESPONSE =
            new AtomicReference<>("{\"code\":0,\"msg\":\"success\"}");
    private static final HttpServer WEBHOOK_STUB = startStub();

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) throws Exception {
        database = Files.createTempFile("lqedu-notify-test-", ".db");
        registry.add("spring.datasource.url",
                () -> "jdbc:sqlite:" + database + "?journal_mode=WAL&foreign_keys=on");
    }

    @AfterAll
    static void tearDown() {
        WEBHOOK_STUB.stop(0);
    }

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void feishuWebhookTestSendsPayloadAndHandlesSuccessAndError() throws Exception {
        String webhookUrl = "http://127.0.0.1:" + WEBHOOK_STUB.getAddress().getPort() + "/hook";
        MvcResult created = mockMvc.perform(post("/api/v1/notifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"告警飞书群","type":"FEISHU_WEBHOOK","scene":"ALERT",
                                 "enabled":true,"webhookUrl":"%s","serviceIds":[]}
                                """.formatted(webhookUrl)))
                .andExpect(status().isCreated())
                .andReturn();
        String id = body(created).get("id").asText();

        NEXT_WEBHOOK_RESPONSE.set("{\"code\":0,\"msg\":\"success\"}");
        mockMvc.perform(post("/api/v1/notifications/{id}/test", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"测试告警推送\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true))
                .andExpect(jsonPath("$.type").value("FEISHU_WEBHOOK"))
                .andExpect(jsonPath("$.latencyMs").isNumber());
        assertThat(LAST_WEBHOOK_BODY.get()).contains("\"msg_type\":\"text\"").contains("测试告警推送");

        NEXT_WEBHOOK_RESPONSE.set("{\"code\":19024,\"msg\":\"Key Words Not Found\"}");
        mockMvc.perform(post("/api/v1/notifications/{id}/test", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(false))
                .andExpect(jsonPath("$.message").value("飞书返回错误码 19024：Key Words Not Found"));
    }

    @Test
    void emailChannelTestValidatesRecipientAndReportsUnreachableSmtp() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/v1/notifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"测试发件箱","type":"EMAIL","scene":"GENERAL","enabled":true,
                                 "smtpHost":"127.0.0.1","smtpPort":1,"smtpUsername":"noreply@example.com",
                                 "smtpPassword":"pass","fromAddress":"noreply@example.com",
                                 "fromName":"FORGE AI LAB","sslEnabled":false,"starttlsEnabled":false,
                                 "dailyLimit":400,"priority":10,"serviceIds":[]}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String id = body(created).get("id").asText();

        mockMvc.perform(post("/api/v1/notifications/{id}/test", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"toEmail\":\"invalid-email\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/notifications/{id}/test", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"toEmail\":\"admin@example.com\",\"message\":\"SMTP 连通性测试\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(false))
                .andExpect(jsonPath("$.type").value("EMAIL"))
                .andExpect(jsonPath("$.target").value("admin@example.com"));
    }

    private JsonNode body(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsByteArray());
    }

    private static HttpServer startStub() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/hook", exchange -> {
                LAST_WEBHOOK_BODY.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                byte[] bytes = NEXT_WEBHOOK_RESPONSE.get().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException("无法启动飞书 WebHook 测试桩", e);
        }
    }
}
