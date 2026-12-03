package cn.sec.hn.lqedu.scheduler.job;

import cn.sec.hn.lqedu.LqeduSchedulerApplication;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 调度器作业受理 + DB 队列状态机 [TD-6.5]。
 */
@SpringBootTest(classes = LqeduSchedulerApplication.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:sched-job;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.flyway.enabled=true",
        "spring.flyway.schemas=sched",
        "spring.flyway.create-schemas=true",
        "lqedu.scheduler.lease-initial-delay-ms=3600000",
        "lqedu.scheduler.lease-recovery-ms=3600000"
})
@AutoConfigureMockMvc
class SchedulerJobApiTest {

    private static final UUID USER = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JobQueueService queue;

    @BeforeEach
    void cleanQueue() {
        jdbc.update("DELETE FROM sched.job_outbox");
        jdbc.update("DELETE FROM sched.job_event");
        jdbc.update("DELETE FROM sched.job");
    }

    @Test
    void submitPersistsAndQueuesWithoutWaitingForProvisioning() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/scheduler/jobs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userId": "11111111-1111-1111-1111-111111111111",
                                  "labId": "lab-001",
                                  "jobType": "workspace",
                                  "imageId": "image-jupyter",
                                  "priority": 80,
                                  "interruptible": true,
                                  "cpuCores": 2,
                                  "memoryMb": 4096,
                                  "gpuCount": 1
                                }
                                """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andExpect(jsonPath("$.jobType").value("WORKSPACE"))
                .andReturn();

        String id = objectMapper.readTree(result.getResponse().getContentAsString())
                .get("id").asText();
        UUID jobId = UUID.fromString(id);

        assertThat(jdbc.queryForObject("SELECT status FROM sched.job WHERE id = ?",
                String.class, jobId)).isEqualTo("QUEUED");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sched.job_event WHERE job_id = ?", Integer.class, jobId))
                .isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sched.job_outbox
                 WHERE job_id = ? AND event_type = 'job.submitted'
                """, Integer.class, jobId)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sched.job_event WHERE job_id = ? AND to_status = 'SUBMITTED'",
                Integer.class, jobId)).isEqualTo(1);

        mockMvc.perform(get("/api/scheduler/jobs/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(USER.toString()))
                .andExpect(jsonPath("$.priority").value(80));
        mockMvc.perform(get("/api/scheduler/jobs").param("status", "QUEUED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
        mockMvc.perform(get("/api/scheduler/jobs/{id}/events", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].fromStatus").doesNotExist())
                .andExpect(jsonPath("$[0].toStatus").value("SUBMITTED"))
                .andExpect(jsonPath("$[1].toStatus").value("QUEUED"));
        mockMvc.perform(get("/api/scheduler/queue/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.queue_depth").value(1))
                .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void claimPicksHighestPriorityAndDrivesLegalLifecycle() throws Exception {
        String low = submit(10, "low-worker");
        String high = submit(90, "high-worker");

        MvcResult claimed = mockMvc.perform(post("/api/scheduler/queue/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workerId\":\"scheduler-1\",\"leaseSeconds\":60}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PLACED"))
                .andExpect(jsonPath("$.leaseOwner").value("scheduler-1"))
                .andReturn();
        JsonNode claimedJob = objectMapper.readTree(claimed.getResponse().getContentAsString());
        assertThat(claimedJob.get("id").asText()).isEqualTo(high);
        assertThat(claimedJob.get("attempt").asInt()).isEqualTo(1);

        for (String target : new String[]{"PROVISIONING", "RUNNING", "PAUSED", "RUNNING",
                "FINISHING", "SUCCEEDED"}) {
            mockMvc.perform(post("/api/scheduler/jobs/{id}/transitions", high)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"targetStatus\":\"" + target + "\",\"reason\":\"测试\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value(target));
        }

        mockMvc.perform(post("/api/scheduler/jobs/{id}/transitions", low)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetStatus\":\"RUNNING\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("SYS-1009")));

        mockMvc.perform(post("/api/scheduler/jobs/{id}/cancel", low)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"学生取消\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELED"));
        mockMvc.perform(post("/api/scheduler/jobs/{id}/transitions", low)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetStatus\":\"QUEUED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("SYS-1009")));
    }

    @Test
    void expiredLeaseReturnsJobToQueueAndCanBeClaimedAgain() throws Exception {
        String id = submit(50, "lease-worker");
        UUID jobId = UUID.fromString(id);

        mockMvc.perform(post("/api/scheduler/queue/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workerId\":\"scheduler-lease\",\"leaseSeconds\":30}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PLACED"));

        jdbc.update("UPDATE sched.job SET lease_until = ? WHERE id = ?",
                Timestamp.from(Instant.now().minusSeconds(5)), jobId);
        assertThat(queue.recoverExpiredLeases()).isEqualTo(1);

        mockMvc.perform(get("/api/scheduler/jobs/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andExpect(jsonPath("$.leaseOwner").doesNotExist())
                .andExpect(jsonPath("$.attempt").value(1));

        mockMvc.perform(post("/api/scheduler/queue/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workerId\":\"scheduler-lease-2\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.attempt").value(2));
    }

    @Test
    void validatesSubmissionAndUnknownJobs() throws Exception {
        mockMvc.perform(post("/api/scheduler/jobs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobType\":\"WORKSPACE\",\"imageId\":\"img\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/scheduler/jobs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId":"11111111-1111-1111-1111-111111111111",
                                 "jobType":"WORKSPACE","imageId":"img",
                                 "deadline":"2020-01-01T00:00:00Z"}
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/scheduler/jobs/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/scheduler/jobs").param("status", "NOT_A_STATUS"))
                .andExpect(status().isBadRequest());
    }

    private String submit(int priority, String labId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/scheduler/jobs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userId": "11111111-1111-1111-1111-111111111111",
                                  "labId": "%s",
                                  "jobType": "WORKSPACE",
                                  "imageId": "image-jupyter",
                                  "priority": %d
                                }
                                """.formatted(labId, priority)))
                .andExpect(status().isAccepted())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("id").asText();
    }
}
