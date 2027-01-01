package cn.sec.hn.lqedu.iam;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

/**
 * IAM 主动通知 API 网关失效用户令牌缓存的轻量客户端：
 * 在账号冻结、角色提权、域主转让、首次归属机构域等触发 token_version 递增的场景下，
 * 立即调用 POST /api/gateway/token-version/evict/{userId} 实现毫秒级全网踢下线。
 * 采用短超时 fail-open 策略，网关不可达时绝不阻塞 IAM 主事务提交。
 */
@Component
public class GatewayEvictionClient {

    private static final Logger log = LoggerFactory.getLogger(GatewayEvictionClient.class);

    private final boolean enabled;
    private final String gatewayBaseUrl;
    private final HttpClient httpClient;

    public GatewayEvictionClient(
            @Value("${lqedu.gateway.evict-enabled:false}") boolean enabled,
            @Value("${lqedu.gateway.base-url:${LQEDU_GATEWAY_URI:http://127.0.0.1:8080}}") String gatewayBaseUrl
    ) {
        this.enabled = enabled;
        this.gatewayBaseUrl = gatewayBaseUrl == null ? "" : gatewayBaseUrl.replaceAll("/+$", "");
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(800))
                .build();
    }

    public boolean evictUser(UUID userId) {
        if (!enabled || userId == null || gatewayBaseUrl.isEmpty()) {
            return false;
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
            return ok;
        } catch (Exception ex) {
            log.debug("网关令牌缓存驱逐跳过（网关未就绪）: userId={}, reason={}", userId, ex.getMessage());
            return false;
        }
    }
}
