package cn.sec.hn.lqedu.console.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

/**
 * 服务探活：HTTP GET 健康路径，返回可达性、版本与时延，并支持携带 Basic/Token 凭据验证。
 */
@Component
public class ServiceProbeClient {

    public record Result(boolean ok, int statusCode, String version, long latencyMs,
                         String message, String endpoint) {
    }

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private final ObjectMapper mapper = new ObjectMapper();

    public Result probe(ServiceCatalog.Entry entry, String host) {
        return probeUrl(compose(entry, host), null);
    }

    public Result probeUrl(String endpoint) {
        return probeUrl(endpoint, null);
    }

    public Result probeUrl(String endpoint, HttpHeaders authHeaders) {
        long start = System.nanoTime();
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(5))
                    .GET();
            if (authHeaders != null) {
                authHeaders.forEach((name, values) -> {
                    for (String value : values) {
                        builder.header(name, value);
                    }
                });
            }
            HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            long latency = (System.nanoTime() - start) / 1_000_000;
            int status = response.statusCode();
            boolean ok = status < 400;
            String version = extractVersion(response.body());
            String message;
            if (ok) {
                message = "连接成功";
            } else if (status == 401 || status == 403) {
                message = "认证失败（HTTP " + status + "），请检查通信用户名/密码或令牌";
            } else {
                message = "HTTP " + status;
            }
            return new Result(ok, status, version, latency, message, endpoint);
        } catch (Exception e) {
            long latency = (System.nanoTime() - start) / 1_000_000;
            String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            return new Result(false, 0, null, latency, "连接失败：" + reason, endpoint);
        }
    }

    public String baseUrl(ServiceCatalog.Entry entry, String host) {
        return entry.protocol().toLowerCase() + "://" + host + ":" + entry.port();
    }

    public String compose(ServiceCatalog.Entry entry, String host) {
        String path = entry.healthPath().startsWith("/") ? entry.healthPath() : "/" + entry.healthPath();
        return baseUrl(entry, host) + path;
    }

    private String extractVersion(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        try {
            return findVersion(mapper.readTree(body));
        } catch (Exception e) {
            return null;
        }
    }

    private String findVersion(JsonNode node) {
        if (node == null || !node.isObject()) {
            return null;
        }
        JsonNode direct = node.get("version");
        if (direct != null && direct.isTextual() && !direct.asText().isBlank()) {
            return direct.asText();
        }
        for (String key : List.of("build", "app", "info")) {
            String found = findVersion(node.get(key));
            if (found != null) {
                return found;
            }
        }
        return null;
    }
}