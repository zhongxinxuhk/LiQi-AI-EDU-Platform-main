package cn.sec.hn.lqedu.console.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 数据源生命周期契约 [TD-5.3.6 / TD-5.3.7 / ACR-4]。
 */
@SpringBootTest(properties = {
        "lqedu.middleware.verify-on-startup=false",
        "lqedu.console.auth.admin-username=test-admin",
        "lqedu.console.auth.admin-password=test-admin"
})
@AutoConfigureMockMvc(addFilters = false)
class DatasourceLifecycleTest {

    private static Path database;

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) throws Exception {
        database = Files.createTempFile("lqedu-datasource-lifecycle-", ".db");
        registry.add("spring.datasource.url",
                () -> "jdbc:sqlite:" + database + "?journal_mode=WAL&foreign_keys=on");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void enableLockUnlockAndDisableFollowLifecycleRules() throws Exception {
        String id = createDatasource("lifecycle-primary", "DRAFT");

        mockMvc.perform(post("/api/v1/datasources/{id}/enable", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ACTIVE"))
                .andExpect(jsonPath("$.locked").value(0));

        mockMvc.perform(post("/api/v1/datasources/{id}/lock", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"变更前锁定\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.locked").value(1))
                .andExpect(jsonPath("$.lock_reason").value("变更前锁定"))
                .andExpect(jsonPath("$.locked_by").value("console"));

        mockMvc.perform(put("/api/v1/datasources/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"不应写入\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("已锁定")));

        mockMvc.perform(delete("/api/v1/datasources/{id}", id))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/datasources/{id}/unlock", id))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/datasources/{id}/unlock", id)
                        .requestAttr("lqedu.roles", List.of("PLATFORM_APPROVER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.locked").value(0))
                .andExpect(jsonPath("$.locked_at").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.lock_reason").value(org.hamcrest.Matchers.nullValue()));

        mockMvc.perform(put("/api/v1/datasources/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"解锁后可修改\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("解锁后可修改"));

        mockMvc.perform(post("/api/v1/datasources/{id}/disable", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("DISABLED"));

        mockMvc.perform(post("/api/v1/datasources/{id}/enable", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ACTIVE"));
    }

    @Test
    void disableBoundDatasourceRequiresConfirmationAndReason() throws Exception {
        String id = createDatasource("lifecycle-bound", "ACTIVE");
        jdbc.update("""
                INSERT INTO sys_datasource_binding(
                    id, datasource_id, service_code, schema_name, read_write_split,
                    created_at, role, enabled, sync_state, sync_note, updated_at, version)
                VALUES (?, ?, 'iam', 'public', 0, datetime('now'), 'PRIMARY', 1,
                        'SYNCED', '测试绑定', datetime('now'), 0)
                """, UUID.randomUUID().toString(), id);

        mockMvc.perform(post("/api/v1/datasources/{id}/disable", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/datasources/{id}/disable", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirm\":true}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/datasources/{id}/disable", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirm\":true,\"reason\":\"计划维护\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("DISABLED"));
    }

    @Test
    void lockRequiresActiveDatasourceAndEnableRequiresConnectionFields() throws Exception {
        String draft = createDatasource("lifecycle-draft", "DRAFT");
        mockMvc.perform(post("/api/v1/datasources/{id}/lock", draft))
                .andExpect(status().isConflict());

        String incomplete = createDatasource("lifecycle-incomplete", "DRAFT", null);
        mockMvc.perform(post("/api/v1/datasources/{id}/enable", incomplete))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("连接信息不完整")));
    }

    private String createDatasource(String name, String state) throws Exception {
        return createDatasource(name, state, "127.0.0.1");
    }

    private String createDatasource(String name, String state, String host) throws Exception {
        String body = """
                {"name":"%s","role":"BUSINESS","engine":"POSTGRESQL",
                 "host":%s,"port":5432,"databaseName":"lqedu","username":"root",
                 "password":"test","state":"%s"}
                """.formatted(name, host == null ? "null" : "\"" + host + "\"", state);
        MvcResult created = mockMvc.perform(post("/api/v1/datasources")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode result = json.readTree(created.getResponse().getContentAsString());
        assertThat(result.get("state").asText()).isEqualTo(state);
        return result.get("id").asText();
    }
}
