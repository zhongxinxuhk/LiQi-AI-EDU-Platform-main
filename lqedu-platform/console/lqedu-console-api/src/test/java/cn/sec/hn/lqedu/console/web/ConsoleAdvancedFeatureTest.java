package cn.sec.hn.lqedu.console.web;

import cn.sec.hn.lqedu.console.security.SecretCodec;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 底座高级能力综合集成测试：
 * 覆盖 ACR-3/5（主备节点）、ACR-7（复制脚本与延迟）、ACR-8（双人审批工单）、
 * ACR-9/10（迁移断点与校验）、ACR-11（LogSink 与 Spill）、
 * UI-11/12（算力池与 κ 标定）、UI-15（任务队列）、UI-18（账号/密钥轮换/在线备份）。
 */
@SpringBootTest(properties = {
        "lqedu.middleware.verify-on-startup=false",
        "lqedu.console.auth.admin-username=test-admin",
        "lqedu.console.auth.admin-password=test-admin",
        "lqedu.tasks.dispatch-interval-ms=60000"
})
@AutoConfigureMockMvc(addFilters = false)
class ConsoleAdvancedFeatureTest {

    private static Path database;
    private static Path spillDir;
    private static Path backupDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        database = Files.createTempFile("lqedu-console-adv-", ".db");
        spillDir = Files.createTempDirectory("lqedu-spill-");
        backupDir = Files.createTempDirectory("lqedu-backup-");
        registry.add("spring.datasource.url",
                () -> "jdbc:sqlite:" + database + "?journal_mode=WAL&foreign_keys=on");
        registry.add("lqedu.logsink.spill-dir", () -> spillDir.toString());
        registry.add("lqedu.console.backup-dir", () -> backupDir.toString());
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private SecretCodec secretCodec;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void datasourceNodesEnforceUniquePrimaryAndStandbyDisable() throws Exception {
        String dsId = createDatasource("ha-pg-" + suffix(), "BUSINESS", "POSTGRESQL", "ACTIVE");

        MvcResult p1 = mockMvc.perform(post("/api/v1/datasources/{id}/nodes", dsId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"role":"PRIMARY","host":"10.0.0.1","port":5432,
                                 "databaseName":"lqedu","username":"pg","password":"secret","weight":100}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("PRIMARY"))
                .andReturn();
        String primaryNodeId = json.readTree(p1.getResponse().getContentAsString()).path("id").asText();

        // 第二个 PRIMARY 必须被拒绝 SYS-1005 (ACR-3)
        mockMvc.perform(post("/api/v1/datasources/{id}/nodes", dsId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"role":"PRIMARY","host":"10.0.0.2","port":5432,
                                 "databaseName":"lqedu","username":"pg","password":"secret"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("SYS-1005")));

        MvcResult s1 = mockMvc.perform(post("/api/v1/datasources/{id}/nodes", dsId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"role":"STANDBY","host":"10.0.0.3","port":5432,
                                 "databaseName":"lqedu","username":"pg","password":"secret","weight":80}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("STANDBY"))
                .andReturn();
        String standbyNodeId = json.readTree(s1.getResponse().getContentAsString()).path("id").asText();

        // 禁用 PRIMARY 被拒 (ACR-5)
        mockMvc.perform(post("/api/v1/datasources/{id}/nodes/{nodeId}/disable", dsId, primaryNodeId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("SYS-1005")));

        // 禁用 STANDBY 移除读权重 (ACR-5)
        mockMvc.perform(post("/api/v1/datasources/{id}/nodes/{nodeId}/disable", dsId, standbyNodeId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(0))
                .andExpect(jsonPath("$.weight").value(0));
    }

    @Test
    void replicationScriptAndLagUpdate() throws Exception {
        String dsId = createDatasource("repl-pg-" + suffix(), "BUSINESS", "POSTGRESQL", "ACTIVE");

        mockMvc.perform(post("/api/v1/datasources/{id}/replication/script", dsId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"standbyHost\":\"10.0.0.9\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.script_text").value(containsString("primary_conninfo")))
                .andExpect(jsonPath("$.script_text").value(containsString("wal_level = replica")));

        mockMvc.perform(post("/api/v1/datasources/{id}/replication/lag", dsId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lagSeconds\":1.2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("HEALTHY"))
                .andExpect(jsonPath("$.lag_seconds").value(1.2));

        mockMvc.perform(post("/api/v1/datasources/{id}/replication/lag", dsId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lagSeconds\":15.0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("LAGGING"));
    }

    @Test
    void changeTicketDualApprovalAndExecution() throws Exception {
        String dsId = createDatasource("ticket-pg-" + suffix(), "BUSINESS", "POSTGRESQL", "ACTIVE");

        MvcResult created = mockMvc.perform(post("/api/v1/datasource-changes")
                        .requestAttr("lqedu.actor", "alice")
                        .requestAttr("lqedu.roles", List.of("PLATFORM_OPERATOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"datasourceId":"%s","kind":"PARAM","reason":"扩容连接池",
                                 "targetSpec":{"poolMin":4,"poolMax":40}}
                                """.formatted(dsId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.state").value("PENDING"))
                .andReturn();
        String ticketId = json.readTree(created.getResponse().getContentAsString()).path("id").asText();

        // 未审批执行返回 403 (ACR-8)
        mockMvc.perform(post("/api/v1/datasource-changes/{id}/execute", ticketId)
                        .requestAttr("lqedu.actor", "alice"))
                .andExpect(status().isForbidden());

        // 提交人自己审批返回 403 (ACR-8)
        mockMvc.perform(post("/api/v1/datasource-changes/{id}/approve", ticketId)
                        .requestAttr("lqedu.actor", "alice")
                        .requestAttr("lqedu.roles", List.of("PLATFORM_APPROVER")))
                .andExpect(status().isForbidden());

        // 另一位 APPROVER 审批通过
        mockMvc.perform(post("/api/v1/datasource-changes/{id}/approve", ticketId)
                        .requestAttr("lqedu.actor", "bob")
                        .requestAttr("lqedu.roles", List.of("PLATFORM_APPROVER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("APPROVED"))
                .andExpect(jsonPath("$.approved_by").value("bob"));

        // 执行生效并更新 pool_max
        mockMvc.perform(post("/api/v1/datasource-changes/{id}/execute", ticketId)
                        .requestAttr("lqedu.actor", "alice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("DONE"));

        Integer poolMax = jdbc.queryForObject("SELECT pool_max FROM sys_datasource WHERE id = ?", Integer.class, dsId);
        assertThat(poolMax).isEqualTo(40);

        // 回滚恢复原 pool_max
        mockMvc.perform(post("/api/v1/datasource-changes/{id}/rollback", ticketId)
                        .requestAttr("lqedu.actor", "bob"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ROLLED_BACK"));
        Integer restoredMax = jdbc.queryForObject("SELECT pool_max FROM sys_datasource WHERE id = ?", Integer.class, dsId);
        assertThat(restoredMax).isEqualTo(20);
    }

    @Test
    void migrationCheckpointsAndChecksumMismatchPreventsCutover() throws Exception {
        String srcId = createDatasource("mig-src-" + suffix(), "BUSINESS", "POSTGRESQL", "ACTIVE");
        String dstId = createDatasource("mig-dst-" + suffix(), "BUSINESS", "KINGBASE", "ACTIVE");
        String svcCode = "migsvc-" + suffix();
        jdbc.update("""
                INSERT INTO sys_datasource_binding(id, datasource_id, service_code, schema_name,
                                                   read_write_split, role, enabled, sync_state, created_at)
                VALUES (?, ?, ?, 'public', 0, 'PRIMARY', 1, 'SYNCED', datetime('now'))
                """, UUID.randomUUID().toString(), srcId, svcCode);

        // 1) 校验不通过：任务 FAILED 且绑定不切换 (ACR-10)
        MvcResult failRes = mockMvc.perform(post("/api/v1/migrations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sourceDatasourceId":"%s","targetDatasourceId":"%s",
                                 "serviceCode":"%s","simulateChecksumMismatch":true}
                                """.formatted(srcId, dstId, svcCode)))
                .andExpect(status().isCreated())
                .andReturn();
        String failTaskId = json.readTree(failRes.getResponse().getContentAsString()).path("id").asText();
        String failState = waitTerminalState(failTaskId);
        assertThat(failState).isEqualTo("FAILED");

        String boundAfterFail = jdbc.queryForObject(
                "SELECT datasource_id FROM sys_datasource_binding WHERE service_code = ? AND enabled = 1",
                String.class, svcCode);
        assertThat(boundAfterFail).isEqualTo(srcId);

        // 2) 校验通过：任务 SUCCEEDED，落盘 checkpoint 并切换绑定 (ACR-9 / ACR-10)
        MvcResult okRes = mockMvc.perform(post("/api/v1/migrations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sourceDatasourceId":"%s","targetDatasourceId":"%s",
                                 "serviceCode":"%s","simulateChecksumMismatch":false}
                                """.formatted(srcId, dstId, svcCode)))
                .andExpect(status().isCreated())
                .andReturn();
        String okTaskId = json.readTree(okRes.getResponse().getContentAsString()).path("id").asText();
        String okState = waitTerminalState(okTaskId);
        assertThat(okState).isEqualTo("SUCCEEDED");

        mockMvc.perform(get("/api/v1/migrations/{id}/checkpoints", okTaskId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(8));

        String boundAfterOk = jdbc.queryForObject(
                "SELECT datasource_id FROM sys_datasource_binding WHERE service_code = ? AND enabled = 1",
                String.class, svcCode);
        assertThat(boundAfterOk).isEqualTo(dstId);
    }

    @Test
    void logSinkLocalAndClickHouseSpillReplay() throws Exception {
        // 确保无启用中的 CH 数据源 -> LOCAL
        jdbc.update("UPDATE sys_datasource SET state = 'DISABLED' WHERE engine = 'CLICKHOUSE'");
        mockMvc.perform(post("/api/v1/logsink/ingest")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"level\":\"INFO\",\"service\":\"test\",\"message\":\"local log\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sink").value("LOCAL"))
                .andExpect(jsonPath("$.spilled").value(false));

        // 注册不可达的 ACTIVE ClickHouse 日志库 -> 触发 spill 文件缓冲 (ACR-11)
        String chId = createDatasource("ch-log-" + suffix(), "LOG", "CLICKHOUSE", "ACTIVE");
        mockMvc.perform(post("/api/v1/logsink/ingest")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"level\":\"WARN\",\"service\":\"test\",\"message\":\"spilled log\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sink").value("SPILL"))
                .andExpect(jsonPath("$.spilled").value(true));

        mockMvc.perform(get("/api/v1/logsink/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("CLICKHOUSE"))
                .andExpect(jsonPath("$.spillFileCount").value(1));

        // 兜底回灌清空 spill 文件
        mockMvc.perform(post("/api/v1/logsink/replay?fallbackToLocal=true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.replayedEvents").value(1))
                .andExpect(jsonPath("$.filesCleared").value(1));

        jdbc.update("UPDATE sys_datasource SET state = 'DISABLED' WHERE id = ?", chId);
    }

    @Test
    void computePoolsGpuKappaAndTaskQueuesWork() throws Exception {
        mockMvc.perform(get("/api/v1/compute/pools"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").exists());

        mockMvc.perform(post("/api/v1/compute/gpu-models")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"modelCode":"H100-SXM","name":"NVIDIA H100 80GB","vendor":"NVIDIA",
                                 "fp16Tflops":989.0,"vramGb":80.0,"bandwidthGbps":3350.0,
                                 "alpha":0.45,"beta":0.35,"gamma":0.20}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kappa").isNumber());

        mockMvc.perform(put("/api/v1/task-queues/migration")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"concurrency\":3,\"enabled\":true,\"paused\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.concurrency").value(3));
    }

    @Test
    void systemAdminSecretRotationAndSqliteOnlineBackupWork() throws Exception {
        // 账号管理
        MvcResult adminRes = mockMvc.perform(post("/api/v1/system/admins")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"approver_%s","password":"StrongPass123",
                                 "roles":["PLATFORM_APPROVER"]}
                                """.formatted(suffix())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.roles[0]").value("PLATFORM_APPROVER"))
                .andReturn();
        String adminId = json.readTree(adminRes.getResponse().getContentAsString()).path("id").asText();

        mockMvc.perform(post("/api/v1/system/admins/{id}/reset-password", adminId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPassword\":\"RotatedPass456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true));

        // SM4 密钥轮换并验证既有数据源密文仍可还原
        String dsId = createDatasource("sec-pg-" + suffix(), "BUSINESS", "POSTGRESQL", "DRAFT");
        String cipherBefore = jdbc.queryForObject(
                "SELECT password_cipher FROM sys_datasource WHERE id = ?", String.class, dsId);
        assertThat(secretCodec.decrypt(cipherBefore)).isEqualTo("init-pass");

        mockMvc.perform(post("/api/v1/system/secrets/rotate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentVersion").value(2))
                .andExpect(jsonPath("$.reencryptedCount").isNumber());

        String cipherAfter = jdbc.queryForObject(
                "SELECT password_cipher FROM sys_datasource WHERE id = ?", String.class, dsId);
        assertThat(cipherAfter).startsWith("v2:");
        assertThat(secretCodec.decrypt(cipherAfter)).isEqualTo("init-pass");

        // SQLite 在线备份 (VACUUM INTO) + 完整性自检
        MvcResult bkRes = mockMvc.perform(post("/api/v1/system/backups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"自动化测试热备\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.integrity_check").value("ok"))
                .andExpect(jsonPath("$.state").value("SUCCEEDED"))
                .andReturn();
        JsonNode bk = json.readTree(bkRes.getResponse().getContentAsString());
        assertThat(Files.exists(Path.of(bk.path("file_path").asText()))).isTrue();
        assertThat(bk.path("size_bytes").asLong()).isGreaterThan(0);

        mockMvc.perform(post("/api/v1/system/backups/integrity-check"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true));
    }

    private String createDatasource(String name, String role, String engine, String state) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/datasources")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","role":"%s","engine":"%s","host":"127.0.0.1",
                                 "port":1,"databaseName":"lqedu","username":"u",
                                 "password":"init-pass","state":"%s"}
                                """.formatted(name, role, engine, state)))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(res.getResponse().getContentAsString()).path("id").asText();
    }

    private String waitTerminalState(String taskId) throws Exception {
        for (int i = 0; i < 60; i++) {
            String state = jdbc.queryForObject("SELECT state FROM sys_task WHERE id = ?", String.class, taskId);
            if ("SUCCEEDED".equals(state) || "FAILED".equals(state) || "CANCELED".equals(state)) {
                return state;
            }
            Thread.sleep(50);
        }
        return jdbc.queryForObject("SELECT state FROM sys_task WHERE id = ?", String.class, taskId);
    }

    private String suffix() {
        return UUID.randomUUID().toString().substring(0, 6);
    }
}
