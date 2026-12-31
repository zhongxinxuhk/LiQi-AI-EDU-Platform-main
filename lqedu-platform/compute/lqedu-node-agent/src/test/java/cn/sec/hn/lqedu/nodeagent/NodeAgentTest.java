package cn.sec.hn.lqedu.nodeagent;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 节点代理资源采集、工作负载幂等启停与日志流测试 [TD-4.1 / TD-6.4]。
 */
@SpringBootTest(properties = {
        "lqedu.node-agent.node-id=node-test-01",
        "lqedu.node-agent.pool-id=pool-teaching",
        "lqedu.node-agent.total-gpu-count=2",
        "lqedu.node-agent.gpu-model=A100-80G",
        "lqedu.node-agent.image-ids=jupyter/base-notebook:latest,pytorch:2.4",
        "lqedu.node-agent.runtime-mode=SIMULATED",
        "lqedu.node-agent.heartbeat-initial-delay-ms=600000"
})
@AutoConfigureMockMvc
class NodeAgentTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private NodeResourceSampler sampler;

    @Test
    @DisplayName("节点资源采样包含 CPU/内存/GPU 与预热镜像")
    void samplesNodeResources() throws Exception {
        NodeHeartbeatRequest sample = sampler.sample();
        assertThat(sample.nodeId()).isEqualTo("node-test-01");
        assertThat(sample.poolId()).isEqualTo("pool-teaching");
        assertThat(sample.totalCpuCores()).isGreaterThanOrEqualTo(1);
        assertThat(sample.totalMemoryMb()).isGreaterThanOrEqualTo(512);
        assertThat(sample.totalGpuCount()).isEqualTo(2);
        assertThat(sample.imageIds()).containsExactly("jupyter/base-notebook:latest", "pytorch:2.4");

        mockMvc.perform(get("/api/agent/resources"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nodeId").value("node-test-01"))
                .andExpect(jsonPath("$.gpuModel").value("A100-80G"));
    }

    @Test
    @DisplayName("工作负载按 attemptId 幂等启停并输出日志流")
    void launchesLogsAndDestroysWorkloadIdempotently() throws Exception {
        UUID attemptId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String payload = """
                {
                  "attemptId": "%s",
                  "jobId": "%s",
                  "userId": "%s",
                  "labId": "lab-pytorch-linear",
                  "imageId": "jupyter/base-notebook:latest",
                  "cpuCores": 2,
                  "memoryMb": 2048,
                  "basePath": "/api/workspaces/%s/proxy/jupyter"
                }
                """.formatted(attemptId, jobId, userId, attemptId);

        mockMvc.perform(post("/api/agent/workloads/launch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("RUNNING"))
                .andExpect(jsonPath("$.instanceId").isNotEmpty())
                .andExpect(jsonPath("$.workspaceUrl").value("/api/workspaces/" + attemptId + "/proxy/jupyter/lab"));

        // 幂等重入不报错、保持同一实例
        mockMvc.perform(post("/api/agent/workloads/launch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("RUNNING"));

        mockMvc.perform(get("/api/agent/workloads/{attemptId}/logs", attemptId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(2)));

        // 幂等销毁两次均成功
        mockMvc.perform(delete("/api/agent/workloads/{attemptId}", attemptId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("STOPPED"));
        mockMvc.perform(delete("/api/agent/workloads/{attemptId}", attemptId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("STOPPED"));
    }
}
