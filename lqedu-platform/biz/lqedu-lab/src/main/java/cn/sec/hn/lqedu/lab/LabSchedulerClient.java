package cn.sec.hn.lqedu.lab;

import cn.sec.hn.lqedu.common.tracing.TracePropagationInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 实验服务向计算调度器（lqedu-scheduler）异步提交与查询作业的客户端 [TD-7.1]。
 *
 * <p>lqedu-lab 只定义“实验是什么”，绝不直接操作容器或虚拟机。</p>
 */
public interface LabSchedulerClient {

    record SubmittedJob(
            UUID id,
            String status,
            String nodeId,
            String poolId,
            String instanceId,
            String workspaceUrl) {
    }

    SubmittedJob submitJob(UUID userId, String labCode, String imageId,
                           int cpuCores, int memoryMb, int gpuCount, int priority);

    Optional<SubmittedJob> fetchJob(UUID jobId);
}

@Component
class HttpLabSchedulerClient implements LabSchedulerClient {

    private final RestClient client;

    HttpLabSchedulerClient(
            @Value("${lqedu.lab.scheduler-url:http://127.0.0.1:8090}") String schedulerUrl) {
        this.client = RestClient.builder()
                .baseUrl(schedulerUrl)
                .requestInterceptor(TracePropagationInterceptor.INSTANCE)
                .build();
    }

    @Override
    public SubmittedJob submitJob(UUID userId, String labCode, String imageId,
                                  int cpuCores, int memoryMb, int gpuCount, int priority) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("userId", userId);
        body.put("jobType", "LAB_WORKSPACE");
        body.put("labId", labCode);
        body.put("imageId", imageId);
        body.put("cpuCores", cpuCores);
        body.put("memoryMb", memoryMb);
        body.put("gpuCount", gpuCount);
        body.put("priority", priority);
        body.put("interruptible", false);
        return client.post()
                .uri("/api/scheduler/jobs")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(SubmittedJob.class);
    }

    @Override
    public Optional<SubmittedJob> fetchJob(UUID jobId) {
        try {
            SubmittedJob job = client.get()
                    .uri("/api/scheduler/jobs/{id}", jobId)
                    .retrieve()
                    .body(SubmittedJob.class);
            return Optional.ofNullable(job);
        } catch (RuntimeException ignored) {
            return Optional.empty();
        }
    }
}
