package cn.sec.hn.lqedu.common.tracing;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 轻量级 OTLP/HTTP JSON Span 上报器，直连 Grafana Tempo（POST /v1/traces）（ACR-31）。
 *
 * <p>默认异步非阻塞上报，Tempo 不可达时静默降级、绝不阻断业务请求；保留最近 200 条 Span 供本地自检。</p>
 */
public class OtlpSpanExporter {

    private static final Logger log = LoggerFactory.getLogger(OtlpSpanExporter.class);
    private static final int MAX_RECENT = 200;

    public record SpanRecord(
            String serviceName,
            String traceId,
            String spanId,
            String parentSpanId,
            String name,
            int kind,
            long startTimeUnixNano,
            long endTimeUnixNano,
            int statusCode,
            Map<String, String> attributes) {
    }

    private final String serviceName;
    private final String otlpEndpoint;
    private final boolean syncExport;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "lqedu-otlp-exporter");
        t.setDaemon(true);
        return t;
    });
    private final AtomicBoolean warned = new AtomicBoolean();
    private final Deque<SpanRecord> recent = new ConcurrentLinkedDeque<>();

    public OtlpSpanExporter(String serviceName, String otlpEndpoint, boolean syncExport) {
        this.serviceName = (serviceName == null || serviceName.isBlank()) ? "lqedu-service" : serviceName.trim();
        this.otlpEndpoint = (otlpEndpoint == null || otlpEndpoint.isBlank()) ? "" : otlpEndpoint.trim();
        this.syncExport = syncExport;
    }

    public String serviceName() {
        return serviceName;
    }

    public void export(SpanRecord span) {
        recent.addLast(span);
        while (recent.size() > MAX_RECENT) {
            recent.pollFirst();
        }
        if (otlpEndpoint.isEmpty()) {
            return;
        }
        Runnable task = () -> sendOtlpJson(span);
        if (syncExport) {
            task.run();
        } else {
            executor.submit(task);
        }
    }

    public List<SpanRecord> recentSpans() {
        return List.copyOf(recent);
    }

    public String toOtlpPayload(SpanRecord span) throws Exception {
        List<Map<String, Object>> resourceAttrs = List.of(
                attr("service.name", span.serviceName()),
                attr("telemetry.sdk.name", "lqedu-otlp-java"),
                attr("telemetry.sdk.language", "java"));

        List<Map<String, Object>> spanAttrs = new ArrayList<>();
        if (span.attributes() != null) {
            for (Map.Entry<String, String> e : span.attributes().entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    spanAttrs.add(attr(e.getKey(), e.getValue()));
                }
            }
        }

        Map<String, Object> spanObj = new LinkedHashMap<>();
        spanObj.put("traceId", span.traceId());
        spanObj.put("spanId", span.spanId());
        if (span.parentSpanId() != null && !span.parentSpanId().isBlank()) {
            spanObj.put("parentSpanId", span.parentSpanId());
        }
        spanObj.put("name", span.name());
        spanObj.put("kind", span.kind());
        spanObj.put("startTimeUnixNano", String.valueOf(span.startTimeUnixNano()));
        spanObj.put("endTimeUnixNano", String.valueOf(span.endTimeUnixNano()));
        spanObj.put("attributes", spanAttrs);
        spanObj.put("status", Map.of("code", span.statusCode() >= 500 ? 2 : 1));

        Map<String, Object> scopeSpan = Map.of(
                "scope", Map.of("name", "cn.sec.hn.lqedu.tracing", "version", "0.1.0"),
                "spans", List.of(spanObj));
        Map<String, Object> resourceSpan = Map.of(
                "resource", Map.of("attributes", resourceAttrs),
                "scopeSpans", List.of(scopeSpan));
        return json.writeValueAsString(Map.of("resourceSpans", List.of(resourceSpan)));
    }

    private void sendOtlpJson(SpanRecord span) {
        try {
            String body = toOtlpPayload(span);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(otlpEndpoint))
                    .timeout(Duration.ofSeconds(2))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<Void> resp = http.send(request, HttpResponse.BodyHandlers.discarding());
            if (resp.statusCode() >= 300 && warned.compareAndSet(false, true)) {
                log.debug("OTLP Span 上报返回非 2xx：{} ({})", resp.statusCode(), otlpEndpoint);
            }
        } catch (Exception e) {
            if (warned.compareAndSet(false, true)) {
                log.debug("OTLP Tempo 端点暂不可达（{}）：{}", otlpEndpoint, e.getMessage());
            }
        }
    }

    private static Map<String, Object> attr(String key, String value) {
        return Map.of("key", key, "value", Map.of("stringValue", value));
    }
}
