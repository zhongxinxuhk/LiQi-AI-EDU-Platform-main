package cn.sec.hn.lqedu.common.registry;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 可选的服务自注册上报器：启动后上报 manifest，并按心跳续期实例。
 * 只依赖 JDK HttpClient 与 Jackson，避免业务服务为了注册引入额外 Web 客户端。
 */
public class RegistryManifestReporter {

    private static final Logger log = LoggerFactory.getLogger(RegistryManifestReporter.class);

    private final String consoleUrl;
    private final String internalToken;
    private final String serviceCode;
    private final String serviceName;
    private final String version;
    private final String advertiseHost;
    private final String scheme;
    private final String healthPath;
    private final String appCode;
    private final String domain;
    private final String tier;
    private final String owner;
    private final String apiPrefix;
    private final long heartbeatMs;
    private final int configuredPort;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();
    private final ObjectMapper json = new ObjectMapper();
    private final AtomicBoolean warned = new AtomicBoolean();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "lqedu-registry-reporter");
        thread.setDaemon(true);
        return thread;
    });

    private volatile boolean registered;
    private volatile boolean started;
    private volatile String instanceKey;
    private volatile String healthUrl;
    private volatile int actualPort;

    public RegistryManifestReporter(String consoleUrl, String internalToken, String serviceCode,
                                    String serviceName, String version, String advertiseHost,
                                    String scheme, String healthPath, String appCode, String domain,
                                    String tier, String owner, String apiPrefix, long heartbeatMs,
                                    int configuredPort) {
        this.consoleUrl = trimSlash(consoleUrl);
        this.internalToken = internalToken;
        this.serviceCode = serviceCode;
        this.serviceName = serviceName;
        this.version = version;
        this.advertiseHost = advertiseHost;
        this.scheme = scheme;
        this.healthPath = healthPath;
        this.appCode = appCode;
        this.domain = domain;
        this.tier = tier;
        this.owner = owner;
        this.apiPrefix = apiPrefix;
        this.heartbeatMs = Math.max(2_000, heartbeatMs);
        this.configuredPort = configuredPort;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start(ApplicationReadyEvent event) {
        if (!(event.getApplicationContext() instanceof WebServerApplicationContext web)) {
            return;
        }
        int port = web.getWebServer().getPort();
        if (port <= 0) {
            return;
        }
        actualPort = port > 0 ? port : configuredPort;
        String path = healthPath == null || healthPath.isBlank() ? "/actuator/health"
                : healthPath.startsWith("/") ? healthPath : "/" + healthPath;
        healthUrl = scheme + "://" + advertiseHost + ":" + actualPort + path;
        instanceKey = serviceCode + ":" + advertiseHost + ":" + actualPort;
        started = true;
        scheduler.scheduleWithFixedDelay(this::tick, 0, heartbeatMs, TimeUnit.MILLISECONDS);
        log.info("Registry reporter enabled for {} ({})", serviceCode, healthUrl);
    }

    @EventListener(ContextClosedEvent.class)
    public void stop() {
        if (!started) {
            return;
        }
        started = false;
        if (registered) {
            sendHeartbeat("DOWN");
        }
        scheduler.shutdownNow();
    }

    private void tick() {
        if (!started) {
            return;
        }
        if (!registered) {
            register();
            return;
        }
        sendHeartbeat("UP");
    }

    private void register() {
        Map<String, Object> service = new LinkedHashMap<>();
        service.put("code", serviceCode);
        service.put("name", serviceName);
        service.put("appCode", appCode);
        service.put("domain", domain);
        service.put("tier", tier);
        service.put("owner", owner);
        service.put("version", version);
        service.put("healthUrl", healthUrl);
        service.put("apiPrefix", apiPrefix);
        service.put("description", serviceName);
        service.put("lifecycle", "ACTIVE");

        Map<String, Object> instance = new LinkedHashMap<>();
        instance.put("instanceKey", instanceKey);
        instance.put("host", advertiseHost);
        instance.put("port", actualPort);
        instance.put("zone", "default");
        instance.put("version", version);
        instance.put("healthUrl", healthUrl);
        instance.put("state", "UP");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("service", service);
        body.put("instances", List.of(instance));
        int status = post("/api/internal/registry/manifests", body);
        if (status >= 200 && status < 300) {
            registered = true;
            warned.set(false);
            log.info("Registry manifest accepted for {}", serviceCode);
        } else if (status == 404 || status == 401) {
            warnOnce("Registry manifest rejected for " + serviceCode + " (HTTP " + status + ")");
        } else {
            warnOnce("Registry manifest failed for " + serviceCode + " (HTTP " + status + ")");
        }
    }

    private void sendHeartbeat(String state) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("serviceCode", serviceCode);
        body.put("instanceKey", instanceKey);
        body.put("host", advertiseHost);
        body.put("port", actualPort);
        body.put("zone", "default");
        body.put("version", version);
        body.put("healthUrl", healthUrl);
        body.put("state", state);
        int status = post("/api/internal/registry/instances/heartbeat", body);
        if (status >= 200 && status < 300) {
            warned.set(false);
            return;
        }
        if (status == 404) {
            registered = false;
        }
        warnOnce("Registry heartbeat failed for " + serviceCode + " (HTTP " + status + ")");
    }

    private int post(String path, Map<String, Object> body) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(consoleUrl + path))
                    .timeout(Duration.ofSeconds(4))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
            if (internalToken != null && !internalToken.isBlank()) {
                builder.header("X-LQEdu-Internal-Token", internalToken);
            }
            HttpResponse<Void> response = http.send(builder.build(),
                    HttpResponse.BodyHandlers.discarding());
            return response.statusCode();
        } catch (Exception e) {
            warnOnce("Registry request failed for " + serviceCode + ": " + e.getClass().getSimpleName());
            return 0;
        }
    }

    private void warnOnce(String message) {
        if (warned.compareAndSet(false, true)) {
            log.warn(message);
        }
    }

    private String trimSlash(String value) {
        if (value == null || value.isBlank()) {
            return "http://127.0.0.1:8099";
        }
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
