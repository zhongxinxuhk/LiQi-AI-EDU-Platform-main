package cn.sec.hn.lqedu.common.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 全平台统一 RabbitMQ 事件发布器（LQEDU-STD-MW-001）：
 * 通过 RabbitMQ Management Publish API 将标准 LqeduEventEnvelope 持久化投递至 lqedu.events.topic，
 * 支持短超时 fail-open 降级，不阻塞核心同步事务。
 */
public class LqeduRabbitPublisher {

    private static final Logger log = LoggerFactory.getLogger(LqeduRabbitPublisher.class);

    private final boolean enabled;
    private final String httpBaseUrl;
    private final String exchange;
    private final String basicAuthHeader;
    private final String sourceService;
    private final HttpClient httpClient;
    private final ObjectMapper mapper = new ObjectMapper();

    public LqeduRabbitPublisher(
            boolean enabled,
            String httpBaseUrl,
            String exchange,
            String username,
            String password,
            String sourceService
    ) {
        this.enabled = enabled;
        this.httpBaseUrl = httpBaseUrl == null ? "" : httpBaseUrl.trim().replaceAll("/+$", "");
        this.exchange = (exchange == null || exchange.isBlank()) ? MqTopologyStandard.EXCHANGE_EVENTS : exchange.trim();
        String u = username == null ? "" : username;
        String p = password == null ? "" : password;
        this.basicAuthHeader = "Basic " + Base64.getEncoder()
                .encodeToString((u + ":" + p).getBytes(StandardCharsets.UTF_8));
        this.sourceService = (sourceService == null || sourceService.isBlank()) ? "lqedu-service" : sourceService;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean publish(String routingKey, String organizationId, Map<String, Object> payload) {
        if (!enabled || routingKey == null || routingKey.isBlank() || httpBaseUrl.isEmpty()) {
            return false;
        }
        LqeduEventEnvelope envelope = LqeduEventEnvelope.of(routingKey, sourceService, organizationId, payload);
        return publishEnvelope(routingKey, envelope);
    }

    public boolean publishEnvelope(String routingKey, LqeduEventEnvelope envelope) {
        if (!enabled || routingKey == null || routingKey.isBlank() || httpBaseUrl.isEmpty()) {
            return false;
        }
        try {
            String endpoint = httpBaseUrl + "/api/exchanges/%2F/" + exchange + "/publish";
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("properties", Map.of(
                    "content_type", "application/json",
                    "delivery_mode", 2,
                    "message_id", envelope.eventId()
            ));
            body.put("routing_key", routingKey);
            body.put("payload", mapper.writeValueAsString(envelope));
            body.put("payload_encoding", "string");

            HttpRequest req = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(3))
                    .header("Content-Type", "application/json")
                    .header("Authorization", basicAuthHeader)
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            boolean ok = resp.statusCode() >= 200 && resp.statusCode() < 300;
            if (!ok) {
                log.warn("RabbitMQ 事件发布返回 HTTP {}: rk={}", resp.statusCode(), routingKey);
            }
            return ok;
        } catch (Exception ex) {
            log.debug("RabbitMQ 事件发布降级跳过 rk={}: {}", routingKey, ex.getMessage());
            return false;
        }
    }
}
