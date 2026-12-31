package cn.sec.hn.lqedu.provisioner.bridge;

import cn.sec.hn.lqedu.common.tracing.TracePropagationInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 供给器与调度器通信客户端：领取 PLACED 作业并回写 PROVISIONING / RUNNING / FAILED。
 */
public interface SchedulerBridgeClient {

    record ClaimedJob(
            UUID id,
            String status,
            String jobType,
            UUID userId,
            String labId,
            String imageId,
            int cpuCores,
            int memoryMb,
            int attempt,
            String nodeId,
            String poolId,
            String traceparent) {

        public ClaimedJob(UUID id, String status, String jobType, UUID userId, String labId,
                          String imageId, int cpuCores, int memoryMb, int attempt,
                          String nodeId, String poolId) {
            this(id, status, jobType, userId, labId, imageId, cpuCores, memoryMb, attempt, nodeId, poolId, null);
        }
    }

    Optional<ClaimedJob> claimNext(String workerId, int leaseSeconds);

    void reportRuntime(UUID jobId, String status, String instanceId, String workspaceUrl, String reason);
}

@Component
class HttpSchedulerBridgeClient implements SchedulerBridgeClient {

    private final RestClient client;

    HttpSchedulerBridgeClient(
            @Value("${lqedu.provisioner.scheduler-url:http://127.0.0.1:8090}") String schedulerUrl) {
        this.client = RestClient.builder()
                .baseUrl(schedulerUrl)
                .requestInterceptor(TracePropagationInterceptor.INSTANCE)
                .build();
    }

    @Override
    public Optional<ClaimedJob> claimNext(String workerId, int leaseSeconds) {
        ResponseEntity<ClaimedJob> response = client.post()
                .uri("/api/scheduler/queue/claim")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("workerId", workerId, "leaseSeconds", leaseSeconds))
                .retrieve()
                .toEntity(ClaimedJob.class);
        if (response.getStatusCode().value() == 204 || response.getBody() == null) {
            return Optional.empty();
        }
        return Optional.of(response.getBody());
    }

    @Override
    public void reportRuntime(UUID jobId, String status, String instanceId,
                              String workspaceUrl, String reason) {
        java.util.LinkedHashMap<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("status", status);
        if (instanceId != null) {
            body.put("instanceId", instanceId);
        }
        if (workspaceUrl != null) {
            body.put("workspaceUrl", workspaceUrl);
        }
        if (reason != null) {
            body.put("reason", reason);
        }
        body.put("actor", "provisioner");
        client.post()
                .uri("/api/scheduler/jobs/{id}/runtime", jobId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toBodilessEntity();
    }
}
