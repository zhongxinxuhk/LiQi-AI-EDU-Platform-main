package cn.sec.hn.lqedu.nodeagent;

import cn.sec.hn.lqedu.common.tracing.TracePropagationInterceptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 定时向调度器上报节点心跳 [TD-6.1 / TD-6.6]。
 *
 * <p>TD 目标链路为 gRPC 双向流；当前先以相同载荷走 HTTP，后续接入 gRPC
 * 时保持 scheduler 侧心跳语义不变。
 */
@Component
public class NodeHeartbeatClient {

    private static final Logger log = LoggerFactory.getLogger(NodeHeartbeatClient.class);

    private final RestClient client;
    private final NodeResourceSampler sampler;
    private volatile boolean lastFailed;

    public NodeHeartbeatClient(
            NodeResourceSampler sampler,
            @Value("${lqedu.node-agent.scheduler-url:http://127.0.0.1:8090}") String schedulerUrl) {
        this.sampler = sampler;
        this.client = RestClient.builder()
                .baseUrl(schedulerUrl)
                .requestInterceptor(TracePropagationInterceptor.INSTANCE)
                .build();
    }

    @Scheduled(fixedDelayString = "${lqedu.node-agent.heartbeat-interval-ms:5000}",
            initialDelayString = "${lqedu.node-agent.heartbeat-initial-delay-ms:1000}")
    public void heartbeat() {
        sendHeartbeatNow();
    }

    public boolean sendHeartbeatNow() {
        try {
            client.post()
                    .uri("/api/scheduler/nodes/heartbeat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(sampler.sample())
                    .retrieve()
                    .toBodilessEntity();
            if (lastFailed) {
                log.info("节点心跳已恢复");
            }
            lastFailed = false;
            return true;
        } catch (RestClientException error) {
            if (!lastFailed) {
                log.warn("节点心跳发送失败：{}", error.getMessage());
            }
            lastFailed = true;
            return false;
        }
    }
}
