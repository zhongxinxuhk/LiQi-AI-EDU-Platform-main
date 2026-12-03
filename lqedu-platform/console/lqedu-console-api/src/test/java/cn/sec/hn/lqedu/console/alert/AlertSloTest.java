package cn.sec.hn.lqedu.console.alert;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 告警规则 / 事件归并 / SLO 达标 [TD-5.7 / UI-16 / ACR-22..23 的治理延伸]。
 */
@SpringBootTest(properties = {
        "lqedu.middleware.verify-on-startup=false",
        "lqedu.registry.enabled=false",
        "lqedu.console.monitor.initial-delay-ms=3600000",
        "lqedu.registry.stale-initial-delay-ms=3600000",
        "lqedu.alerts.initial-delay-ms=3600000",
        "lqedu.console.auth.admin-username=test-admin",
        "lqedu.console.auth.admin-password=test-admin"
})
@AutoConfigureMockMvc(addFilters = false)
class AlertSloTest {

    private static Path database;

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) throws Exception {
        database = Files.createTempFile("lqedu-alert-slo-", ".db");
        registry.add("spring.datasource.url",
                () -> "jdbc:sqlite:" + database + "?journal_mode=WAL&foreign_keys=on");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void ruleFiresAcknowledgesSilencesAndResolves() throws Exception {
        String serviceId = serviceId("console-api");
        jdbc.update("DELETE FROM sys_service_instance WHERE service_id = ?", serviceId);
        jdbc.update("""
                INSERT INTO sys_service_instance(id, service_id, instance_key, host, port, state,
                    last_seen_at, last_checked_at, created_at, updated_at)
                VALUES (?, ?, 'console-api:127.0.0.1:8099', '127.0.0.1', 8099, 'DOWN',
                        datetime('now'), datetime('now'), datetime('now'), datetime('now'))
                """, UUID.randomUUID().toString(), serviceId);
        jdbc.update("UPDATE sys_service SET state = 'DOWN' WHERE id = ?", serviceId);

        mockMvc.perform(post("/api/v1/alerts/rules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "测试实例离线",
                                  "serviceCode": "console-api",
                                  "metric": "INSTANCE_DOWN",
                                  "comparator": ">=",
                                  "threshold": 1,
                                  "windowMinutes": 5,
                                  "severity": "CRITICAL",
                                  "enabled": true
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.service_code").value("console-api"))
                .andExpect(jsonPath("$.metric").value("INSTANCE_DOWN"));

        mockMvc.perform(post("/api/v1/alerts/evaluate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firing").value(org.hamcrest.Matchers.greaterThan(0)));

        String eventId = jdbc.queryForObject("""
                SELECT e.id FROM sys_alert_event e JOIN sys_alert_rule r ON r.id = e.rule_id
                WHERE r.name = '测试实例离线' AND e.status = 'FIRING'
                """, String.class);
        assertThat(eventId).isNotBlank();

        mockMvc.perform(get("/api/v1/alerts/events").param("status", "FIRING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].rule_name").exists());

        mockMvc.perform(post("/api/v1/alerts/events/{id}/ack", eventId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACKED"))
                .andExpect(jsonPath("$.acked_by").isNotEmpty());

        mockMvc.perform(post("/api/v1/alerts/events/{id}/silence", eventId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"minutes\":30}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.silenced_until").isNotEmpty());

        mockMvc.perform(post("/api/v1/alerts/rules/{id}/silence", ruleId("测试实例离线"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"minutes\":15}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.silenced").value(1));

        jdbc.update("UPDATE sys_service_instance SET state = 'UP' WHERE service_id = ?", serviceId);
        jdbc.update("UPDATE sys_service SET state = 'UP' WHERE id = ?", serviceId);
        mockMvc.perform(post("/api/v1/alerts/evaluate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolved").value(org.hamcrest.Matchers.greaterThan(0)));
        Map<String, Object> resolved = jdbc.queryForMap("""
                SELECT status, resolved_at FROM sys_alert_event WHERE id = ?
                """, eventId);
        assertThat(resolved.get("status")).isEqualTo("RESOLVED");
        assertThat(resolved.get("resolved_at")).isNotNull();

        mockMvc.perform(get("/api/v1/alerts/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rules").isNumber())
                .andExpect(jsonPath("$.slo.total").isNumber());

        // 规则删除级联清理事件，避免残留永远无法再评估的触发中事件。
        jdbc.update("UPDATE sys_service_instance SET state = 'DOWN' WHERE service_id = ?", serviceId);
        jdbc.update("UPDATE sys_service SET state = 'DOWN' WHERE id = ?", serviceId);
        mockMvc.perform(post("/api/v1/alerts/evaluate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firing").value(org.hamcrest.Matchers.greaterThan(0)));

        String ruleId = ruleId("测试实例离线");
        mockMvc.perform(delete("/api/v1/alerts/rules/{id}", ruleId))
                .andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_alert_rule WHERE id = ?", Integer.class, ruleId)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_alert_event WHERE rule_id = ?",
                Integer.class, ruleId)).isZero();
    }

    @Test
    void sloComputesAttainmentAndBreachFromHealthMinutes() throws Exception {
        String serviceId = serviceId("console-api");
        String minute = Instant.now().truncatedTo(ChronoUnit.MINUTES).toString();
        jdbc.update("""
                INSERT OR REPLACE INTO sys_health_minute(service_id, instance_key, minute, probes,
                    failures, p95_latency_ms, latency_sum_ms, latency_max_ms, updated_at)
                VALUES (?, 'slo-test', ?, 4, 1, NULL, 480, 160, datetime('now'))
                """, serviceId, minute);
        jdbc.update("""
                INSERT OR REPLACE INTO sys_health_minute(service_id, instance_key, minute, probes,
                    failures, p95_latency_ms, latency_sum_ms, latency_max_ms, updated_at)
                VALUES (?, 'slo-test-p95', ?, 0, 0, 50, 50, 50, datetime('now'))
                """, serviceId, minute);
        jdbc.update("""
                INSERT OR REPLACE INTO sys_health_minute(service_id, instance_key, minute, probes,
                    failures, p95_latency_ms, latency_sum_ms, latency_max_ms, updated_at)
                VALUES (?, 'slo-test-p95-bad', ?, 0, 0, 500, 500, 500, datetime('now'))
                """, serviceId, minute);

        mockMvc.perform(get("/api/v1/slos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.service_code == 'console-api')].status")
                        .value(org.hamcrest.Matchers.hasItem("BREACHED")))
                .andExpect(jsonPath("$[?(@.service_code == 'console-api')].value")
                        .value(org.hamcrest.Matchers.hasItem(0.75)));

        mockMvc.perform(post("/api/v1/slos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "底座 API 时延",
                                  "serviceCode": "console-api",
                                  "metric": "P95_LATENCY",
                                  "target": 0.9,
                                  "thresholdMs": 100,
                                  "windowDays": 7,
                                  "enabled": true
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("BREACHED"))
                .andExpect(jsonPath("$.value").value(0.5))
                .andExpect(jsonPath("$.total_samples").value(2));

        mockMvc.perform(post("/api/v1/slos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "非法目标",
                                  "serviceCode": "console-api",
                                  "metric": "AVAILABILITY",
                                  "target": 1.2,
                                  "windowDays": 7
                                }
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/v1/slos/{id}", sloId("底座 API 时延"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"target\":0.3,\"thresholdMs\":100}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("HEALTHY"))
                .andExpect(jsonPath("$.error_budget_remaining_percent")
                        .value(org.hamcrest.Matchers.greaterThan(0.0)));
    }

    private String serviceId(String code) {
        return jdbc.queryForObject("SELECT id FROM sys_service WHERE code = ?", String.class, code);
    }

    private String ruleId(String name) {
        return jdbc.queryForObject(
                "SELECT id FROM sys_alert_rule WHERE name = ?", String.class, name);
    }

    private String sloId(String name) {
        return jdbc.queryForObject("SELECT id FROM sys_slo WHERE name = ?", String.class, name);
    }
}
