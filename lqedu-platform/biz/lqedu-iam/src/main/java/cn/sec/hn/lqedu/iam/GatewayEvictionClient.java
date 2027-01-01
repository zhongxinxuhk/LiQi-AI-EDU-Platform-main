package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.cache.CacheKeyStandard;
import cn.sec.hn.lqedu.common.cache.LqeduRedisClient;
import cn.sec.hn.lqedu.common.mq.LqeduRabbitPublisher;
import cn.sec.hn.lqedu.common.mq.MqTopologyStandard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

/**
 * IAM 实时会话驱逐三联动客户端（LQEDU-STD-MW-001）：
 * 1) 立即 DEL 共享 Redis 令牌缓存（lqedu:iam:tv:{userId}），多副本网关秒级一致生效；
 * 2) 向 RabbitMQ lqedu.events.topic 广播 iam.user.evicted 标准事件（供多副本网关与审计异步订阅）；
 * 3) 可选 HTTP 直连网关 /api/gateway/token-version/evict/{userId} 兜底。
 */
@Component
public class GatewayEvictionClient {

    private static final Logger log = LoggerFactory.getLogger(GatewayEvictionClient.class);

    private final boolean enabled;
    private final String gatewayBaseUrl;
    private final HttpClient httpClient;
    private final LqeduRedisClient redisClient;
    private final LqeduRabbitPublisher rabbitPublisher;

    public GatewayEvictionClient(boolean enabled, String gatewayBaseUrl) {
        this(enabled, gatewayBaseUrl, null, null);
    }

    @Autowired
    public GatewayEvictionClient(
            @Value("${lqedu.gateway.evict-enabled:false}") boolean enabled,
            @Value("${lqedu.gateway.base-url:${LQEDU_GATEWAY_URI:http://127.0.0.1:8080}}") String gatewayBaseUrl,
            LqeduRedisClient redisClient,
            LqeduRabbitPublisher rabbitPublisher
    ) {
        this.enabled = enabled;
        this.gatewayBaseUrl = gatewayBaseUrl == null ? "" : gatewayBaseUrl.replaceAll("/+$", "");
        this.redisClient = redisClient;
        this.rabbitPublisher = rabbitPublisher;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(800))
                .build();
    }

    public boolean evictUser(UUID userId) {
        if (userId == null) {
            return false;
        }
        boolean anyDone = false;
        if (redisClient != null && redisClient.isEnabled()) {
            anyDone |= redisClient.delete(CacheKeyStandard.iamTokenVersion(userId.toString()));
        }
        if (rabbitPublisher != null && rabbitPublisher.isEnabled()) {
            anyDone |= rabbitPublisher.publish(
                    MqTopologyStandard.RK_IAM_USER_EVICTED,
                    null,
                    Map.of("userId", userId.toString(), "reason", "token_version_changed_or_frozen")
            );
        }
        if (!enabled || gatewayBaseUrl.isEmpty()) {
            return anyDone;
        }
        try {
            HttpRequest req = HttpRequest.newBuilder(
                            URI.create(gatewayBaseUrl + "/api/gateway/token-version/evict/" + userId))
                    .timeout(Duration.ofMillis(800))
                    .POST(HttpRequest.BodyPublishers.noBody())
                    .build();
            HttpResponse<Void> resp = httpClient.send(req, HttpResponse.BodyHandlers.discarding());
            boolean ok = resp.statusCode() >= 200 && resp.statusCode() < 300;
            if (!ok) {
                log.warn("网关令牌缓存驱逐返回非 2xx: userId={}, status={}", userId, resp.statusCode());
            }
            return ok || anyDone;
        } catch (Exception ex) {
            log.debug("网关令牌缓存驱逐跳过（网关未就绪）: userId={}, reason={}", userId, ex.getMessage());
            return anyDone;
        }
    }
}
