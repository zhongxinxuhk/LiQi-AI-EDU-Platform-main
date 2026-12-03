package cn.sec.hn.lqedu.console.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

/**
 * 服务探活：HTTP GET 健康路径，返回可达性、版本与时延。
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
        return probeUrl(compose(entry, host));
    }

    public Result probeUrl(String endpoint) {
        long start = System.nanoTime();
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            long latency = (System.nanoTime() - start) / 1_000_000;
            boolean ok = response.statusCode() < 400;
            String version = extractVersion(response.body());
            String message = ok ? "连接成功" : "HTTP " + response.statusCode();
            return new Result(ok, response.statusCode(), version, latency, message, endpoint);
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