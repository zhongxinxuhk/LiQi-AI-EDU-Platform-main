package cn.sec.hn.lqedu.console.registry;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 服务注册与健康双通道 [TD-5.7 / ACR-22 / ACR-23]。
 */
@SpringBootTest(properties = {
        "lqedu.middleware.verify-on-startup=false",
        "lqedu.registry.enabled=false",
        "lqedu.console.monitor.initial-delay-ms=3600000",
        "lqedu.registry.stale-initial-delay-ms=3600000",
        "lqedu.console.auth.admin-username=test-admin",
        "lqedu.console.auth.admin-password=test-admin"
})
@AutoConfigureMockMvc(addFilters = false)
class RegistryMonitorTest {

    private static Path database;

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) throws Exception {
        database = Files.createTempFile("lqedu-registry-monitor-", ".db");
        registry.add("spring.datasource.url",
                () -> "jdbc:sqlite:" + database + "?journal_mode=WAL&foreign_keys=on");
    }

    @Autowired
    private MockMvc mockMvc;

    @Test
    void manifestAndHeartbeatDriveInstanceHealthMatrix() throws Exception {
        HttpServer health = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        health.createContext("/health", exchange -> {
            byte[] body = "{\"status\":\"UP\",\"version\":\"9.9.9\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        health.start();
        try {
            String url = "http://127.0.0.1:" + health.getAddress().getPort() + "/health";
            String manifest = """
                    {
                      "service": {
                        "code": "test-registry",
                        "name": "注册监控测试服务",
                        "appCode": "platform",
                        "domain": "test",
                        "tier": "TEST",
                        "owner": "qa",
                        "version": "1.2.3",
                        "healthUrl": "%s",
                        "lifecycle": "ACTIVE"
                      },
                      "instances": [
                        {
                          "instanceKey": "test-registry:127.0.0.1:%d",
                          "host": "127.0.0.1",
                          "port": %d,
                          "zone": "local",
                          "version": "1.2.3",
                          "healthUrl": "%s",
                          "state": "UP"
                        }
                      ]
                    }
                    """.formatted(url, health.getAddress().getPort(), health.getAddress().getPort(), url);

            mockMvc.perform(post("/api/internal/registry/manifests")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(manifest))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value("test-registry"))
                    .andExpect(jsonPath("$.drift_state").value("IN_SYNC"))
                    .andExpect(jsonPath("$.instance_count").value(1))
                    .andExpect(jsonPath("$.instance_up").value(1))
                    .andExpect(jsonPath("$.state").value("UP"));

            mockMvc.perform(get("/api/v1/services"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.code == 'test-registry')].drift_state").value("IN_SYNC"))
                    .andExpect(jsonPath("$[?(@.code == 'iam')].drift_state").value("DRIFT"));

            mockMvc.perform(post("/api/v1/services/test-registry/probe"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.ok").value(true))
                    .andExpect(jsonPath("$.results[0].ok").value(true))
                    .andExpect(jsonPath("$.results[0].latencyMs").isNumber());

            mockMvc.perform(get("/api/v1/services/test-registry/health").param("minutes", "60"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.service.drift_state").value("IN_SYNC"))
                    .andExpect(jsonPath("$.instances[0].state").value("UP"))
                    .andExpect(jsonPath("$.minutes[0].probes").isNumber())
                    .andExpect(jsonPath("$.minutes[0].p95_latency_ms").isNumber());

            mockMvc.perform(post("/api/internal/registry/instances/heartbeat")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "serviceCode": "test-registry",
                                      "instanceKey": "test-registry:127.0.0.1:%d",
                                      "host": "127.0.0.1",
                                      "port": %d,
                                      "state": "DOWN"
                                    }
                                    """.formatted(health.getAddress().getPort(), health.getAddress().getPort())))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.serviceState").value("DOWN"));

            mockMvc.perform(get("/api/v1/services/test-registry/health"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.service.state").value("DOWN"))
                    .andExpect(jsonPath("$.instances[0].state").value("DOWN"));
        } finally {
            health.stop(0);
        }
    }

    @Test
    void heartbeatForUnknownServiceIsRejected() throws Exception {
        mockMvc.perform(post("/api/internal/registry/instances/heartbeat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"serviceCode\":\"missing-service\",\"instanceKey\":\"x\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("服务未注册，请先上报 manifest"));
    }

    @Test
    void manifestRejectsInvalidHealthUrl() throws Exception {
        mockMvc.perform(post("/api/internal/registry/manifests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"service":{"code":"bad-registry","name":"坏地址","healthUrl":"file:///tmp/x"}}
                                """))
                .andExpect(status().isBadRequest());
    }
}
