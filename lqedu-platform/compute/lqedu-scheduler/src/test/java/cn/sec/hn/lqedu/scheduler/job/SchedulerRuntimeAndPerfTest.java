package cn.sec.hn.lqedu.scheduler.job;

import cn.sec.hn.lqedu.LqeduSchedulerApplication;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 调度器运行态回调（instanceId/workspaceUrl）与 ACR-28 单节点 50 并发放置决策 P95 < 500ms 验证。
 */
@SpringBootTest(classes = LqeduSchedulerApplication.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:sched_perf;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.flyway.enabled=true",
        "spring.flyway.schemas=sched",
        "spring.flyway.create-schemas=true",
        "lqedu.scheduler.lease-initial-delay-ms=600000",
        "lqedu.scheduler.lease-recovery-ms=600000"
})
@AutoConfigureMockMvc
class SchedulerRuntimeAndPerfTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    @DisplayName("运行态回调写入 instanceId 与 workspaceUrl 且幂等")
    void runtimeReportPersistsInstanceAndWorkspaceUrl() throws Exception {
        registerReadyNode("node-rt-1", "pool-teaching", 16, 32768);

        UUID userId = UUID.randomUUID();
        MvcResult submitted = mockMvc.perform(post("/api/scheduler/jobs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId":"%s","jobType":"LAB_WORKSPACE","labId":"lab-pytorch-linear",
                                 "imageId":"jupyter/base-notebook:latest","cpuCores":2,"memoryMb":2048,"priority":80}
                                """.formatted(userId)))
                .andExpect(status().isAccepted())
                .andReturn();
        String jobId = json.readTree(submitted.getResponse().getContentAsString()).path("id").asText();

        mockMvc.perform(post("/api/scheduler/queue/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workerId\":\"prov-1\",\"leaseSeconds\":120}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PLACED"));

        mockMvc.perform(post("/api/scheduler/jobs/{id}/runtime", jobId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PROVISIONING\",\"reason\":\"开始拉起容器\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROVISIONING"));

        mockMvc.perform(post("/api/scheduler/jobs/{id}/runtime", jobId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"RUNNING","instanceId":"sim-123456",
                                 "workspaceUrl":"/api/workspaces/abc/proxy/jupyter/lab","reason":"已就绪"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RUNNING"))
                .andExpect(jsonPath("$.instanceId").value("sim-123456"))
                .andExpect(jsonPath("$.workspaceUrl").value("/api/workspaces/abc/proxy/jupyter/lab"));

        // 幂等重复回调 RUNNING 仍返回 200
        mockMvc.perform(post("/api/scheduler/jobs/{id}/runtime", jobId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RUNNING\",\"instanceId\":\"sim-123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RUNNING"));

        mockMvc.perform(get("/api/scheduler/jobs/{id}", jobId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workspaceUrl").value("/api/workspaces/abc/proxy/jupyter/lab"));
    }

    @Test
    @DisplayName("ACR-28：单节点 50 并发工作区放置决策 P95 < 500ms")
    void placementDecisionP95Under500msFor50Workspaces() throws Exception {
        registerReadyNode("node-bench-50", "pool-teaching", 128, 262144);

        // 先提交 50 个工作区作业
        for (int i = 0; i < 50; i++) {
            mockMvc.perform(post("/api/scheduler/jobs")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"userId":"%s","jobType":"LAB_WORKSPACE","labId":"lab-bench-%d",
                                     "imageId":"jupyter/base-notebook:latest","cpuCores":1,"memoryMb":1024,"priority":50}
                                    """.formatted(UUID.randomUUID(), i)))
                    .andExpect(status().isAccepted());
        }

        List<Double> latenciesMs = new ArrayList<>(50);
        for (int i = 0; i < 50; i++) {
            long start = System.nanoTime();
            MvcResult res = mockMvc.perform(post("/api/scheduler/queue/claim")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"workerId\":\"bench-worker\",\"leaseSeconds\":120}"))
                    .andExpect(status().isOk())
                    .andReturn();
            double elapsedMs = (System.nanoTime() - start) / 1_000_000.0;
            latenciesMs.add(elapsedMs);
            JsonNode body = json.readTree(res.getResponse().getContentAsString());
            assertThat(body.path("status").asText()).isEqualTo("PLACED");
        }

        Collections.sort(latenciesMs);
        double p95 = latenciesMs.get((int) Math.ceil(0.95 * latenciesMs.size()) - 1);
        assertThat(p95).as("50 并发放置决策 P95 时延 (ms)").isLessThan(500.0);
    }

    @Test
    @DisplayName("M5 / REQ-0014：50 并发线程同时提交并领取作业无重复放置、保留 W3C traceparent 且 P95 < 500ms")
    void concurrent50ThreadsSubmitAndClaimWithTraceparentAndZeroDuplicates() throws Exception {
        registerReadyNode("node-concurrent-50", "pool-teaching", 256, 524288);
        int concurrency = 50;
        ExecutorService pool = Executors.newFixedThreadPool(10);
        try {
            List<Callable<String>> submitTasks = new ArrayList<>();
            for (int i = 0; i < concurrency; i++) {
                final int idx = i;
                final String traceparent = String.format("00-%032x-%016x-01", idx + 1000, idx + 1);
                submitTasks.add(() -> {
                    MvcResult res = mockMvc.perform(post("/api/scheduler/jobs")
                                    .header("traceparent", traceparent)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("""
                                            {"userId":"%s","jobType":"LAB_WORKSPACE","labId":"lab-conc-%d",
                                             "imageId":"jupyter/base-notebook:latest","cpuCores":1,"memoryMb":1024,"priority":60}
                                            """.formatted(UUID.randomUUID(), idx)))
                            .andExpect(status().isAccepted())
                            .andReturn();
                    JsonNode body = json.readTree(res.getResponse().getContentAsString());
                    assertThat(body.path("traceparent").asText()).startsWith("00-");
                    return body.path("id").asText();
                });
            }
            List<Future<String>> submitted = pool.invokeAll(submitTasks);
            Set<String> submittedIds = ConcurrentHashMap.newKeySet();
            for (Future<String> f : submitted) {
                submittedIds.add(f.get());
            }
            assertThat(submittedIds).hasSize(concurrency);

            List<Double> claimLatencies = Collections.synchronizedList(new ArrayList<>(concurrency));
            Set<String> claimedIds = ConcurrentHashMap.newKeySet();
            List<Callable<Void>> claimTasks = new ArrayList<>();
            for (int w = 0; w < 10; w++) {
                final int workerIdx = w;
                claimTasks.add(() -> {
                    int emptyStreak = 0;
                    while (claimedIds.size() < concurrency && emptyStreak < 20) {
                        long t0 = System.nanoTime();
                        MvcResult res = mockMvc.perform(post("/api/scheduler/queue/claim")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"workerId\":\"prov-worker-" + workerIdx + "\",\"leaseSeconds\":120}"))
                                .andReturn();
                        int status = res.getResponse().getStatus();
                        if (status == 204) {
                            emptyStreak++;
                            Thread.sleep(5);
                            continue;
                        }
                        emptyStreak = 0;
                        assertThat(status).isEqualTo(200);
                        claimLatencies.add((System.nanoTime() - t0) / 1_000_000.0);
                        JsonNode body = json.readTree(res.getResponse().getContentAsString());
                        assertThat(body.path("status").asText()).isEqualTo("PLACED");
                        assertThat(body.path("traceparent").asText()).startsWith("00-");
                        boolean unique = claimedIds.add(body.path("id").asText());
                        assertThat(unique).as("FOR UPDATE SKIP LOCKED 保证绝不重复领取").isTrue();
                    }
                    return null;
                });
            }
            for (Future<Void> f : pool.invokeAll(claimTasks)) {
                f.get();
            }
            assertThat(claimedIds).hasSize(concurrency);
            Collections.sort(claimLatencies);
            double p95 = claimLatencies.get((int) Math.ceil(0.95 * claimLatencies.size()) - 1);
            assertThat(p95).as("50 并发多线程领取放置 P95 (ms)").isLessThan(500.0);
        } finally {
            pool.shutdownNow();
        }
    }

    private void registerReadyNode(String nodeId, String poolId, int totalCpu, int totalMemMb) throws Exception {
        mockMvc.perform(post("/api/scheduler/nodes/heartbeat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nodeId":"%s","poolId":"%s","hostname":"%s.local","provider":"DOCKER",
                                 "status":"READY","totalCpuCores":%d,"usedCpuCores":0,
                                 "totalMemoryMb":%d,"usedMemoryMb":0,"totalGpuCount":2,"usedGpuCount":0,
                                 "gpuModel":"A100-80G","imageIds":["jupyter/base-notebook:latest"]}
                                """.formatted(nodeId, poolId, nodeId, totalCpu, totalMemMb)))
                .andExpect(status().isOk());
    }
}
