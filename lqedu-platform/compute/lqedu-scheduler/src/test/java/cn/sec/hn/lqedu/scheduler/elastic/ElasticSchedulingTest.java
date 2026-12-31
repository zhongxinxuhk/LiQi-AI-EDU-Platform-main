package cn.sec.hn.lqedu.scheduler.elastic;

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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 异构 GPU 弹性调度集成测试（ACR-32 / ACR-33）：
 * 1) κ 算力当量统一视图与 OpenStack AZ GPU 节点跨云放置（ACR-32）；
 * 2) 跨池借用租约到期自动同步 S3 产物后归还（ACR-33）；
 * 3) 教学时间窗预约与镜像预热；
 * 4) 可抢占科研作业检查点保存与回队恢复，同时保护不可抢占教学作业。
 */
@SpringBootTest(classes = LqeduSchedulerApplication.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:sched_elastic;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.flyway.enabled=true",
        "spring.flyway.schemas=sched",
        "spring.flyway.create-schemas=true",
        "lqedu.scheduler.lease-initial-delay-ms=600000",
        "lqedu.scheduler.lease-recovery-ms=600000",
        "lqedu.scheduler.borrow-reclaim-initial-ms=600000",
        "lqedu.scheduler.borrow-reclaim-ms=600000"
})
@AutoConfigureMockMvc
class ElasticSchedulingTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    @DisplayName("ACR-32：异构 OpenStack AZ GPU 节点纳入 κ 当量视图并完成放置")
    void kappaResourceViewAndOpenStackPlacement() throws Exception {
        // 注册本地 Docker A100-80G (1卡, κ=1.0) 与 OpenStack AZ H100-80G (2卡, κ=2.1052*2)
        mockMvc.perform(post("/api/scheduler/nodes/heartbeat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nodeId":"docker-a100-1","poolId":"pool-local","hostname":"local-1","provider":"DOCKER",
                                 "status":"READY","totalCpuCores":32,"usedCpuCores":0,"totalMemoryMb":65536,"usedMemoryMb":0,
                                 "totalGpuCount":1,"usedGpuCount":0,"gpuModel":"A100-80G",
                                 "imageIds":["pytorch:2.4-cuda12.4-jupyter"]}
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/scheduler/nodes/heartbeat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nodeId":"az-gpu-01","poolId":"pool-openstack-gpu","hostname":"nova-az-01","provider":"OPENSTACK",
                                 "status":"READY","totalCpuCores":64,"usedCpuCores":0,"totalMemoryMb":262144,"usedMemoryMb":0,
                                 "totalGpuCount":2,"usedGpuCount":0,"gpuModel":"H100-80G",
                                 "imageIds":["pytorch:2.4-cuda12.4-jupyter"]}
                                """))
                .andExpect(status().isOk());

        MvcResult viewRes = mockMvc.perform(get("/api/scheduler/kappa-view"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode view = json.readTree(viewRes.getResponse().getContentAsString());
        assertThat(view.path("totalGpuKappa").asDouble()).isGreaterThanOrEqualTo(5.21);

        // 提交需要 2 张 GPU 的作业，只能放置到 OpenStack AZ 节点 az-gpu-01
        mockMvc.perform(post("/api/scheduler/jobs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId":"%s","jobType":"TRAINING","labId":"lab-llm-sft",
                                 "imageId":"pytorch:2.4-cuda12.4-jupyter","cpuCores":8,"memoryMb":16384,
                                 "gpuCount":2,"priority":100}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isAccepted());

        mockMvc.perform(post("/api/scheduler/queue/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workerId\":\"prov-os\",\"leaseSeconds\":120}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PLACED"))
                .andExpect(jsonPath("$.nodeId").value("az-gpu-01"))
                .andExpect(jsonPath("$.poolId").value("pool-openstack-gpu"));
    }

    @Test
    @DisplayName("ACR-33：跨池借用租约到期自动同步 S3 产物后归还算力池")
    void borrowLeaseExpiresSyncsArtifactToS3AndReturnsPool() throws Exception {
        UUID jobId = UUID.randomUUID();
        MvcResult created = mockMvc.perform(post("/api/scheduler/borrows")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fromPoolId":"pool-research","toPoolId":"pool-teaching",
                                 "jobId":"%s","gpuKappa":2.0,"cpuCores":8,"leaseSeconds":-5}
                                """.formatted(jobId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.state").value("ACTIVE"))
                .andReturn();
        String borrowId = json.readTree(created.getResponse().getContentAsString()).path("id").asText();

        mockMvc.perform(post("/api/scheduler/borrows/reclaim-expired"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reclaimed").value(1));

        MvcResult returnedList = mockMvc.perform(get("/api/scheduler/borrows").param("state", "RETURNED"))
                .andExpect(status().isOk())
                .andReturn();
        String body = returnedList.getResponse().getContentAsString();
        assertThat(body).contains(borrowId)
                .contains("s3://lqedu-artifacts/sessions/" + jobId)
                .contains("\"artifact_synced\":true");
    }

    @Test
    @DisplayName("教学时间窗预约、镜像预热与可抢占作业检查点回队恢复")
    void reservationPrewarmAndCheckpointPreemption() throws Exception {
        // 1) 时间窗预约与预热
        MvcResult resv = mockMvc.perform(post("/api/scheduler/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"poolId":"pool-teaching","courseCode":"CS-DL-101","classId":"class-2026-a",
                                 "imageId":"pytorch:2.4-cuda12.4-jupyter","gpuKappa":4.0,"cpuCores":32}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.prewarm_status").value("PENDING"))
                .andReturn();
        String resvId = json.readTree(resv.getResponse().getContentAsString()).path("id").asText();

        mockMvc.perform(post("/api/scheduler/reservations/{id}/prewarm", resvId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.prewarm_status").value("READY"))
                .andExpect(jsonPath("$.state").value("ACTIVE"));

        // 2) 检查点抢占：注册节点并启动一个可抢占科研作业 + 一个不可抢占教学作业
        mockMvc.perform(post("/api/scheduler/nodes/heartbeat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nodeId":"node-preempt-1","poolId":"pool-teaching","hostname":"preempt-1","provider":"DOCKER",
                                 "status":"READY","totalCpuCores":32,"usedCpuCores":0,"totalMemoryMb":65536,"usedMemoryMb":0,
                                 "totalGpuCount":2,"usedGpuCount":0,"gpuModel":"A100-80G",
                                 "imageIds":["jupyter/base-notebook:latest"]}
                                """))
                .andExpect(status().isOk());

        // 可抢占科研作业
        String researchJobId = submitAndRunJob(true, 10);
        // 不可抢占教学作业
        String teachingJobId = submitAndRunJob(false, 90);

        // 不可抢占作业禁止抢占 → 409
        mockMvc.perform(post("/api/scheduler/jobs/{id}/preempt", teachingJobId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"测试保护\"}"))
                .andExpect(status().isConflict());

        // 可抢占作业保存检查点并回到 QUEUED
        mockMvc.perform(post("/api/scheduler/jobs/{id}/preempt", researchJobId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"课堂教学高峰抢占\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andExpect(jsonPath("$.checkpointUri").value(
                        "s3://lqedu-artifacts/checkpoints/" + researchJobId + "/attempt-1.tar"));
    }

    private String submitAndRunJob(boolean interruptible, int priority) throws Exception {
        MvcResult submitted = mockMvc.perform(post("/api/scheduler/jobs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId":"%s","jobType":"LAB_WORKSPACE","labId":"lab-preempt",
                                 "imageId":"jupyter/base-notebook:latest","cpuCores":2,"memoryMb":2048,
                                 "priority":%d,"interruptible":%s}
                                """.formatted(UUID.randomUUID(), priority, interruptible)))
                .andExpect(status().isAccepted())
                .andReturn();
        String jobId = json.readTree(submitted.getResponse().getContentAsString()).path("id").asText();

        mockMvc.perform(post("/api/scheduler/queue/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workerId\":\"prov-preempt\",\"leaseSeconds\":120}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/scheduler/jobs/{id}/runtime", jobId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PROVISIONING\",\"reason\":\"拉起容器\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROVISIONING"));

        mockMvc.perform(post("/api/scheduler/jobs/{id}/runtime", jobId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RUNNING\",\"instanceId\":\"inst-" + jobId.substring(0, 6) + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RUNNING"));
        return jobId;
    }
}
