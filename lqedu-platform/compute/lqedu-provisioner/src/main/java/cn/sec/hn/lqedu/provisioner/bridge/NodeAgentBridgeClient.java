package cn.sec.hn.lqedu.provisioner.bridge;

import cn.sec.hn.lqedu.common.tracing.TracePropagationInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 供给器与节点代理（lqedu-node-agent）通信客户端：下发 launch/destroy 与拉取日志。
 */
public interface NodeAgentBridgeClient {

    record AgentLaunchResult(
            UUID attemptId,
            String instanceId,
            String host,
            int port,
            String workspaceUrl,
            String status) {
    }

    boolean isRemoteAgentEnabled();

    AgentLaunchResult launch(UUID attemptId, UUID jobId, UUID userId, String labId,
                             String imageId, int cpuCores, int memoryMb, String basePath);

    void destroy(UUID attemptId);

    List<String> logs(UUID attemptId, int tail);
}

@Component
class HttpNodeAgentBridgeClient implements NodeAgentBridgeClient {

    private final boolean enabled;
    private final RestClient client;

    HttpNodeAgentBridgeClient(
            @Value("${lqedu.provisioner.node-agent-enabled:false}") boolean enabled,
            @Value("${lqedu.provisioner.node-agent-url:http://127.0.0.1:9100}") String nodeAgentUrl) {
        this.enabled = enabled;
        this.client = RestClient.builder()
                .baseUrl(nodeAgentUrl)
                .requestInterceptor(TracePropagationInterceptor.INSTANCE)
                .build();
    }

    @Override
    public boolean isRemoteAgentEnabled() {
        return enabled;
    }

    @Override
    public AgentLaunchResult launch(UUID attemptId, UUID jobId, UUID userId, String labId,
                                    String imageId, int cpuCores, int memoryMb, String basePath) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("attemptId", attemptId);
        body.put("jobId", jobId);
        body.put("userId", userId);
        body.put("labId", labId);
        body.put("imageId", imageId);
        body.put("cpuCores", cpuCores);
        body.put("memoryMb", memoryMb);
        body.put("basePath", basePath);
        return client.post()
                .uri("/api/agent/workloads/launch")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(AgentLaunchResult.class);
    }

    @Override
    public void destroy(UUID attemptId) {
        client.delete()
                .uri("/api/agent/workloads/{attemptId}", attemptId)
                .retrieve()
                .toBodilessEntity();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<String> logs(UUID attemptId, int tail) {
        Map<String, Object> body = client.get()
                .uri("/api/agent/workloads/{attemptId}/logs?tail={tail}", attemptId, tail)
                .retrieve()
                .body(Map.class);
        if (body == null || !(body.get("lines") instanceof List<?> lines)) {
            return List.of();
        }
        return lines.stream().map(String::valueOf).toList();
    }
}
