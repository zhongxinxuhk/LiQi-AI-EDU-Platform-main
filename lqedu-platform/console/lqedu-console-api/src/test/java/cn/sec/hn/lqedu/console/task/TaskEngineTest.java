package cn.sec.hn.lqedu.console.task;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务引擎状态机与租约恢复 [TD-5.5 / ACR-14 / ACR-15]。
 */
@SpringBootTest(properties = {
        "lqedu.middleware.verify-on-startup=false",
        "lqedu.console.auth.admin-username=test-admin",
        "lqedu.console.auth.admin-password=test-admin",
        "lqedu.tasks.dispatch-enabled=false"
})
@AutoConfigureMockMvc(addFilters = false)
class TaskEngineTest {

    private static Path database;

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) throws Exception {
        database = Files.createTempFile("lqedu-task-engine-", ".db");
        registry.add("spring.datasource.url",
                () -> "jdbc:sqlite:" + database + "?journal_mode=WAL&foreign_keys=on");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TaskService tasks;

    @Test
    void stateMachineFollowsAllowedTransitionsAndRejectsIllegalOnes() throws Exception {
        String id = insertTask("QUEUED", 0, 3);

        mockMvc.perform(post("/api/v1/tasks/{id}/start", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("RUNNING"));

        mockMvc.perform(post("/api/v1/tasks/{id}/pause", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("PAUSED"));

        mockMvc.perform(post("/api/v1/tasks/{id}/resume", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("QUEUED"));

        mockMvc.perform(post("/api/v1/tasks/{id}/block", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("BLOCKED"));

        mockMvc.perform(post("/api/v1/tasks/{id}/unblock", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("QUEUED"));

        mockMvc.perform(post("/api/v1/tasks/{id}/start", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("RUNNING"));

        mockMvc.perform(post("/api/v1/tasks/{id}/cancel", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CANCELED"));

        mockMvc.perform(post("/api/v1/tasks/{id}/start", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("SYS-1009")));

        Integer events = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_task_event WHERE task_id = ?", Integer.class, id);
        assertThat(events).isGreaterThanOrEqualTo(7);
    }

    @Test
    void retryIsOnlyAllowedForFailedTasksWithAttemptsRemaining() throws Exception {
        String retryable = insertTask("FAILED", 1, 3);
        mockMvc.perform(post("/api/v1/tasks/{id}/retry", retryable))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("QUEUED"));

        String exhausted = insertTask("FAILED", 3, 3);
        mockMvc.perform(post("/api/v1/tasks/{id}/retry", exhausted))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("重试次数已用尽")));
    }

    @Test
    void expiredLeaseRequeriesRunningTaskAndExhaustedAttemptsFails() throws Exception {
        String recoverable = insertTask("RUNNING", 1, 3);
        jdbc.update("""
                UPDATE sys_task SET lease_owner = 'dead-worker',
                       lease_until = datetime('now', '-1 minute') WHERE id = ?
                """, recoverable);
        String exhausted = insertTask("RUNNING", 3, 3);
        jdbc.update("""
                UPDATE sys_task SET lease_owner = 'dead-worker',
                       lease_until = datetime('now', '-1 minute') WHERE id = ?
                """, exhausted);

        tasks.recoverExpiredLeases();

        assertThat(state(recoverable)).isEqualTo("QUEUED");
        assertThat(state(exhausted)).isEqualTo("FAILED");
        assertThat(leaseOwner(recoverable)).isNull();
        assertThat(leaseOwner(exhausted)).isNull();
    }

    @Test
    void timeoutMarksRunningTaskFailed() throws Exception {
        String id = insertTask("RUNNING", 1, 3);
        jdbc.update("""
                UPDATE sys_task SET lease_owner = 'slow-worker',
                       started_at = datetime('now', '-10 minutes'),
                       timeout_seconds = 1 WHERE id = ?
                """, id);

        tasks.failTimedOut();

        assertThat(state(id)).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject(
                "SELECT error_detail FROM sys_task WHERE id = ?", String.class, id))
                .contains("超时");
    }

    private String insertTask(String state, int attempts, int maxAttempts) {
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO sys_task(id, queue_code, type, title, state, payload_json,
                                     progress_current, progress_total, attempts, max_attempts,
                                     timeout_seconds, scheduled_at, created_at, updated_at)
                VALUES (?, 'probe', 'SERVICE_PROBE', 'task-engine-test', ?, '{}',
                        0, 100, ?, ?, 3600, datetime('now'), datetime('now'), datetime('now'))
                """, id, state, attempts, maxAttempts);
        return id;
    }

    private String state(String id) {
        return jdbc.queryForObject("SELECT state FROM sys_task WHERE id = ?", String.class, id);
    }

    private String leaseOwner(String id) {
        return jdbc.queryForObject("SELECT lease_owner FROM sys_task WHERE id = ?", String.class, id);
    }
}
