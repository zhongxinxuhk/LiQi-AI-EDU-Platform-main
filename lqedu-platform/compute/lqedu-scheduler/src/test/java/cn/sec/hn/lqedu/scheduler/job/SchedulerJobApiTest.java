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
        jdbc.update("DELETE FROM sched.placement_decision");
        jdbc.update("DELETE FROM sched.resource_view");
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
        registerNode("node-a", 8, 2, 16384, 2048, 2, 0, "image-jupyter");
        String low = submit(10, "low-worker");
        String high = submit(90, "high-worker");

        MvcResult claimed = mockMvc.perform(post("/api/scheduler/queue/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workerId\":\"scheduler-1\",\"leaseSeconds\":60}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PLACED"))
                .andExpect(jsonPath("$.leaseOwner").value("scheduler-1"))
                .andExpect(jsonPath("$.nodeId").value("node-a"))
                .andExpect(jsonPath("$.poolId").value("pool-default"))
                .andReturn();
        JsonNode claimedJob = objectMapper.readTree(claimed.getResponse().getContentAsString());
        assertThat(claimedJob.get("id").asText()).isEqualTo(high);
        assertThat(claimedJob.get("attempt").asInt()).isEqualTo(1);

        mockMvc.perform(get("/api/scheduler/jobs/{id}/placement", high))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nodeId").value("node-a"))
                .andExpect(jsonPath("$.candidateCount").value(1))
                .andExpect(jsonPath("$.scoreDetail.selectedNodeId").value("node-a"))
                .andExpect(jsonPath("$.scoreDetail.candidates[0].nodeId").value("node-a"));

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
        registerNode("node-lease", 4, 0, 8192, 512, 0, 0, "image-jupyter");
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
                .andExpect(jsonPath("$.nodeId").doesNotExist())
                .andExpect(jsonPath("$.attempt").value(1));

        mockMvc.perform(post("/api/scheduler/queue/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workerId\":\"scheduler-lease-2\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.attempt").value(2));
    }

    @Test
    void claimRequiresFreshReadyNodeAndRecordsPlacement() throws Exception {
        String id = submit(50, "no-node");
        mockMvc.perform(post("/api/scheduler/queue/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workerId\":\"scheduler-no-node\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("没有满足资源需求")));
        mockMvc.perform(get("/api/scheduler/jobs/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("QUEUED"));

        registerNode("node-fresh", 8, 1, 16384, 1024, 0, 0, "image-jupyter");
        mockMvc.perform(get("/api/scheduler/resource-view"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].nodeId").value("node-fresh"))
                .andExpect(jsonPath("$[0].fresh").value(true))
                .andExpect(jsonPath("$[0].freeCpuCores").value(7));

        mockMvc.perform(post("/api/scheduler/queue/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workerId\":\"scheduler-fresh\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PLACED"))
                .andExpect(jsonPath("$.nodeId").value("node-fresh"));

        jdbc.update("UPDATE sched.resource_view SET last_heartbeat_at = ? WHERE node_id = ?",
                Timestamp.from(Instant.now().minusSeconds(60)), "node-fresh");
        String second = submit(50, "stale-node");
        mockMvc.perform(post("/api/scheduler/queue/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workerId\":\"scheduler-stale\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(get("/api/scheduler/jobs/{id}", second))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("QUEUED"));
    }

    @Test
    void placementPrefersHigherScoreAndAuditsAllCandidates() throws Exception {
        registerNode("node-low", 8, 1, 16384, 1024, 0, 0, "image-jupyter");
        registerNode("node-high", 8, 6, 16384, 14336, 0, 0, "image-jupyter");
        String id = submit(50, "scored");

        mockMvc.perform(post("/api/scheduler/queue/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workerId\":\"scheduler-score\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PLACED"))
                .andExpect(jsonPath("$.nodeId").value("node-high"));

        mockMvc.perform(get("/api/scheduler/jobs/{id}/placement", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nodeId").value("node-high"))
                .andExpect(jsonPath("$.candidateCount").value(2))
                .andExpect(jsonPath("$.scoreDetail.selectedNodeId").value("node-high"))
                .andExpect(jsonPath("$.scoreDetail.candidates[0].nodeId").value("node-high"))
                .andExpect(jsonPath("$.scoreDetail.candidates[1].nodeId").value("node-low"))
                .andExpect(jsonPath("$.scoreDetail.weights.utilization").value(0.45));
    }

    @Test
    void rejectsInvalidHeartbeat() throws Exception {
        mockMvc.perform(post("/api/scheduler/nodes/heartbeat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nodeId":"bad-node","totalCpuCores":4,"usedCpuCores":8,
                                 "totalMemoryMb":1024,"usedMemoryMb":0}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("已用 CPU")));
        mockMvc.perform(get("/api/scheduler/resource-view/absent"))
                .andExpect(status().isNotFound());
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

    private void registerNode(String nodeId, int totalCpu, int usedCpu, int totalMemory,
                              int usedMemory, int totalGpu, int usedGpu, String imageId)
            throws Exception {
        mockMvc.perform(post("/api/scheduler/nodes/heartbeat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "nodeId":"%s","poolId":"pool-default","hostname":"%s.local",
                                  "provider":"DOCKER","status":"READY",
                                  "totalCpuCores":%d,"usedCpuCores":%d,
                                  "totalMemoryMb":%d,"usedMemoryMb":%d,
                                  "totalGpuCount":%d,"usedGpuCount":%d,
                                  "imageIds":["%s"]
                                }
                                """.formatted(nodeId, nodeId, totalCpu, usedCpu, totalMemory,
                                usedMemory, totalGpu, usedGpu, imageId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fresh").value(true));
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
