package cn.sec.hn.lqedu.console.registry;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.service.ServiceProbeClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 三级注册：应用 → 服务契约 → 实例；双通道健康：实例心跳 + 主动探测。
 * 服务目录写入以底座 SQLite 为权威，实例运行态最终由 Nacos 对接（P7）替换直连上报。
 */
@Component
public class RegistryService {

    public record InstancePayload(String instanceKey, String host, Integer port, String zone,
                                  String version, String healthUrl, String state) {
    }

    public record ServiceManifest(String code, String name, String appCode, String domain,
                                  String tier, String owner, String gitSha, String buildTime,
                                  String apiPrefix, String openapiUrl, String healthUrl,
                                  String metricsUrl, List<String> eventTopics, String description,
                                  String lifecycle, String internalEndpoint) {
        public ServiceManifest(String code, String name, String appCode, String domain,
                               String tier, String owner, String gitSha, String buildTime,
                               String apiPrefix, String openapiUrl, String healthUrl,
                               String metricsUrl, List<String> eventTopics, String description,
                               String lifecycle) {
            this(code, name, appCode, domain, tier, owner, gitSha, buildTime,
                    apiPrefix, openapiUrl, healthUrl, metricsUrl, eventTopics, description,
                    lifecycle, null);
        }
    }

    public record ManifestRequest(ServiceManifest service, List<InstancePayload> instances) {
    }

    public record HeartbeatRequest(String serviceCode, String instanceKey, String host, Integer port,
                                   String zone, String version, String healthUrl, String state) {
    }

    private final JdbcTemplate jdbc;
    private final ServiceDirectory directory;
    private final ServiceProbeClient probes;
    private final HealthAggregator health;
    private final ObjectMapper json = new ObjectMapper();
    private final int instanceTtlSeconds;

    public RegistryService(JdbcTemplate jdbc, ServiceDirectory directory, ServiceProbeClient probes,
                           HealthAggregator health,
                           @Value("${lqedu.registry.instance-ttl-seconds:30}") int instanceTtlSeconds) {
        this.jdbc = jdbc;
        this.directory = directory;
        this.probes = probes;
        this.health = health;
        this.instanceTtlSeconds = Math.max(5, instanceTtlSeconds);
    }

    public Map<String, Object> register(ManifestRequest request) {
        ServiceManifest service = request == null ? null : request.service();
        if (service == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少 manifest.service");
        }
        String code = clean(service.code());
        String name = clean(service.name());
        if (code == null || !code.matches("^[a-z0-9][a-z0-9-]{0,63}$")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "服务编码格式不正确");
        }
        if (name == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少服务名称");
        }
        URI healthUri = parseHealthUrl(service.healthUrl());
        String appCode = service.appCode() == null || service.appCode().isBlank()
                ? "platform" : clean(service.appCode());
        String appId = ensureApp(appCode);
        String protocol = healthUri.getScheme().toUpperCase();
        int port = healthUri.getPort() > 0 ? healthUri.getPort()
                : "HTTPS".equals(protocol) ? 443 : 80;
        String endpoint = protocol.toLowerCase() + "://" + healthUri.getHost() + ":" + port;
        String healthPath = healthUri.getPath() == null || healthUri.getPath().isBlank()
                ? "/" : healthUri.getPath();
        String lifecycle = service.lifecycle() == null ? "ACTIVE" : service.lifecycle();
        if (!List.of("ACTIVE", "BETA", "DEPRECATED", "RETIRED").contains(lifecycle)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "lifecycle 不合法");
        }

        String manifestJson;
        try {
            manifestJson = json.writeValueAsString(service);
        } catch (Exception e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "manifest 无法序列化");
        }
        String topics = null;
        if (service.eventTopics() != null) {
            try {
                topics = json.writeValueAsString(service.eventTopics());
            } catch (Exception e) {
                topics = null;
            }
        }

        String internalEndpoint = clean(service.internalEndpoint());
        Map<String, Object> existing = directory.findRow(code);
        if (existing == null) {
            jdbc.update("""
                    INSERT INTO sys_service(id, app_id, code, name, endpoint, protocol, port,
                                           health_path, description, domain, tier, owner, git_sha,
                                           build_time, api_prefix, openapi_url, health_url,
                                           metrics_url, event_topics, manifest_json, drift_state,
                                           lifecycle, registered_at, enabled, state, address_source,
                                           internal_endpoint, created_at, updated_at, version)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?,
                            'IN_SYNC', ?, datetime('now'), 1, 'UNKNOWN', 'AUTO', ?,
                            datetime('now'), datetime('now'), 0)
                    """, UUID.randomUUID().toString(), appId, code, name, endpoint, protocol, port,
                    healthPath, service.description(), service.domain(), service.tier(),
                    service.owner(), service.gitSha(), service.buildTime(), service.apiPrefix(),
                    service.openapiUrl(), service.healthUrl(), service.metricsUrl(), topics,
                    manifestJson, lifecycle, internalEndpoint);
        } else {
            boolean manualLocked = "MANUAL".equalsIgnoreCase(String.valueOf(existing.get("address_source")))
                    && existing.get("endpoint") != null && !String.valueOf(existing.get("endpoint")).isBlank();
            if (manualLocked) {
                jdbc.update("""
                        UPDATE sys_service
                        SET app_id = ?, name = ?, description = COALESCE(?, description), domain = ?,
                            tier = ?, owner = ?, git_sha = ?, build_time = ?, api_prefix = ?,
                            openapi_url = ?, metrics_url = ?, event_topics = ?,
                            manifest_json = ?, drift_state = 'IN_SYNC', lifecycle = ?,
                            internal_endpoint = COALESCE(?, internal_endpoint),
                            registered_at = datetime('now'), enabled = 1,
                            updated_at = datetime('now'), version = version + 1
                        WHERE code = ?
                        """, appId, name, service.description(),
                        service.domain(), service.tier(), service.owner(), service.gitSha(),
                        service.buildTime(), service.apiPrefix(), service.openapiUrl(),
                        service.metricsUrl(), topics, manifestJson, lifecycle, internalEndpoint,
                        code);
            } else {
                jdbc.update("""
                        UPDATE sys_service
                        SET app_id = ?, name = ?, endpoint = ?, protocol = ?, port = ?,
                            health_path = ?, description = COALESCE(?, description), domain = ?,
                            tier = ?, owner = ?, git_sha = ?, build_time = ?, api_prefix = ?,
                            openapi_url = ?, health_url = ?, metrics_url = ?, event_topics = ?,
                            manifest_json = ?, drift_state = 'IN_SYNC', lifecycle = ?,
                            internal_endpoint = COALESCE(?, internal_endpoint),
                            address_source = 'AUTO',
                            registered_at = datetime('now'), enabled = 1,
                            updated_at = datetime('now'), version = version + 1
                        WHERE code = ?
                        """, appId, name, endpoint, protocol, port, healthPath, service.description(),
                        service.domain(), service.tier(), service.owner(), service.gitSha(),
                        service.buildTime(), service.apiPrefix(), service.openapiUrl(),
                        service.healthUrl(), service.metricsUrl(), topics, manifestJson, lifecycle,
                        internalEndpoint, code);
            }
        }

        String serviceId = String.valueOf(directory.findRow(code).get("id"));
        jdbc.update("DELETE FROM sys_service_instance WHERE service_id = ? AND instance_key LIKE 'manual:%'",
                serviceId);
        List<InstancePayload> instances = request.instances() == null ? List.of() : request.instances();
        if (instances.isEmpty()) {
            instances = List.of(defaultInstance(code, healthUri, service.healthUrl()));
        }
        for (InstancePayload instance : instances) {
            upsertInstance(serviceId, instance, service.healthUrl(), true);
        }
        refreshServiceState(serviceId);
        return directory.getByCode(code);
    }

    public Map<String, Object> heartbeat(HeartbeatRequest request) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少心跳内容");
        }
        Map<String, Object> service = directory.findRow(request.serviceCode());
        if (service == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "服务未注册，请先上报 manifest");
        }
        String state = request.state() == null ? "UP" : request.state().toUpperCase();
        if (!List.of("UP", "DOWN", "DRAINING").contains(state)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "实例状态不合法");
        }
        String serviceId = String.valueOf(service.get("id"));
        InstancePayload payload = new InstancePayload(request.instanceKey(), request.host(),
                request.port(), request.zone(), request.version(), request.healthUrl(), state);
        upsertInstance(serviceId, payload, String.valueOf(service.get("health_url")), true);
        refreshServiceState(serviceId);
        return Map.of("ok", true, "serviceState", directory.findRow(request.serviceCode()).get("state"));
    }

    public List<Map<String, Object>> probeConfiguredServices() {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, code, health_url, endpoint, health_path FROM sys_service
                WHERE enabled = 1 AND code IS NOT NULL
                  AND ((health_url IS NOT NULL AND health_url <> '')
                       OR (endpoint IS NOT NULL AND endpoint <> ''))
                """);
        List<Map<String, Object>> results = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            results.addAll(probeRow(row));
        }
        return results;
    }

    public List<Map<String, Object>> probeService(String code) {
        Map<String, Object> row = directory.findRow(code);
        if (row == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "服务不存在");
        }
        if (!"1".equals(String.valueOf(row.get("enabled")))) {
            throw new ApiException(HttpStatus.CONFLICT, "服务未启用，不能主动探测");
        }
        return probeRow(row);
    }

    public Map<String, Object> health(String code, int minutes) {
        Map<String, Object> service = directory.getByCode(code);
        String serviceId = String.valueOf(service.get("id"));
        int window = Math.max(1, Math.min(minutes, 7 * 24 * 60));
        String from = Instant.now().minus(window, ChronoUnit.MINUTES)
                .truncatedTo(ChronoUnit.MINUTES).toString();
        List<Map<String, Object>> instances = directory.instances(serviceId);
        for (Map<String, Object> instance : instances) {
            List<Map<String, Object>> latest = jdbc.queryForList("""
                    SELECT p95_latency_ms, probes, failures FROM sys_health_minute
                    WHERE service_id = ? AND instance_key = ?
                    ORDER BY minute DESC LIMIT 1
                    """, serviceId, instance.get("instance_key"));
            if (!latest.isEmpty()) {
                instance.put("p95_latency_ms", latest.get(0).get("p95_latency_ms"));
                instance.put("minute_probes", latest.get(0).get("probes"));
                instance.put("minute_failures", latest.get(0).get("failures"));
            }
        }
        List<Map<String, Object>> series = jdbc.queryForList("""
                SELECT instance_key, minute, probes, failures, p95_latency_ms,
                       latency_sum_ms, latency_max_ms
                FROM sys_health_minute
                WHERE service_id = ? AND minute >= ?
                ORDER BY minute DESC, instance_key
                LIMIT 2000
                """, serviceId, from);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("service", service);
        body.put("instances", instances);
        body.put("minutes", series);
        return body;
    }

    public void refreshServiceState(String serviceId) {
        Map<String, Object> counts = jdbc.queryForMap("""
                SELECT COALESCE(SUM(CASE WHEN state = 'UP' THEN 1 ELSE 0 END), 0) AS up,
                       COALESCE(SUM(CASE WHEN state = 'DOWN' THEN 1 ELSE 0 END), 0) AS down
                FROM sys_service_instance WHERE service_id = ?
                """, serviceId);
        int up = ((Number) counts.get("up")).intValue();
        int down = ((Number) counts.get("down")).intValue();
        String state = up > 0 ? "UP" : down > 0 ? "DOWN" : "UNKNOWN";
        jdbc.update("UPDATE sys_service SET state = ?, updated_at = datetime('now') WHERE id = ?",
                state, serviceId);
    }

    @Scheduled(fixedDelayString = "${lqedu.registry.stale-check-ms:15000}",
            initialDelayString = "${lqedu.registry.stale-initial-delay-ms:20000}")
    public void markStaleInstances() {
        String modifier = "-" + instanceTtlSeconds + " seconds";
        List<String> serviceIds = jdbc.queryForList("""
                SELECT DISTINCT service_id FROM sys_service_instance
                WHERE state IN ('UP','DRAINING')
                  AND (last_seen_at IS NULL OR last_seen_at < datetime('now', ?))
                  AND (last_checked_at IS NULL OR last_checked_at < datetime('now', ?))
                """, String.class, modifier, modifier);
        if (serviceIds.isEmpty()) {
            return;
        }
        jdbc.update("""
                UPDATE sys_service_instance
                SET state = 'DOWN', last_note = '心跳与主动探测均超时', updated_at = datetime('now')
                WHERE state IN ('UP','DRAINING')
                  AND (last_seen_at IS NULL OR last_seen_at < datetime('now', ?))
                  AND (last_checked_at IS NULL OR last_checked_at < datetime('now', ?))
                """, modifier, modifier);
        serviceIds.forEach(this::refreshServiceState);
    }

    @Scheduled(cron = "${lqedu.registry.retention-cron:0 20 3 * * *}")
    public void purgeHealthMinutes() {
        String cutoff = Instant.now().minus(7, ChronoUnit.DAYS)
                .truncatedTo(ChronoUnit.MINUTES).toString();
        jdbc.update("DELETE FROM sys_health_minute WHERE minute < ?", cutoff);
        health.purgeBefore(cutoff);
    }

    private List<Map<String, Object>> probeRow(Map<String, Object> service) {
        String serviceId = String.valueOf(service.get("id"));
        String code = String.valueOf(service.get("code"));
        String fallbackUrl = effectiveHealthUrl(service);
        List<Map<String, Object>> instances = directory.instances(serviceId);
        if (instances.isEmpty()) {
            if (fallbackUrl == null) {
                return List.of();
            }
            ServiceProbeClient.Result result = probes.probeUrl(fallbackUrl);
            String state = result.ok() ? "UP" : "DOWN";
            upsertInstance(serviceId, new InstancePayload("manual:" + code,
                    null, null, "manual", null, fallbackUrl, state), fallbackUrl, result.ok());
            updateInstanceProbe(serviceId, "manual:" + code, result, instanceTtlSeconds);
            health.record(serviceId, "manual:" + code, result.ok(), result.latencyMs());
            refreshServiceState(serviceId);
            return List.of(resultView("manual:" + code, result));
        }

        List<Map<String, Object>> results = new ArrayList<>();
        for (Map<String, Object> instance : instances) {
            String instanceKey = String.valueOf(instance.get("instance_key"));
            String url = instance.get("health_url") == null || String.valueOf(instance.get("health_url")).isBlank()
                    ? fallbackUrl : String.valueOf(instance.get("health_url"));
            if (url == null) {
                continue;
            }
            ServiceProbeClient.Result result = probes.probeUrl(url);
            updateInstanceProbe(serviceId, instanceKey, result, instanceTtlSeconds);
            health.record(serviceId, instanceKey, result.ok(), result.latencyMs());
            results.add(resultView(instanceKey, result));
        }
        refreshServiceState(serviceId);
        return results;
    }

    private void updateInstanceProbe(String serviceId, String instanceKey,
                                     ServiceProbeClient.Result result, int ttlSeconds) {
        String note = result.ok()
                ? "HTTP " + result.statusCode() + " · " + result.latencyMs() + "ms"
                : result.message();
        jdbc.update("""
                UPDATE sys_service SET app_version = COALESCE(?, app_version),
                       last_checked_at = datetime('now'), last_note = ?,
                       updated_at = datetime('now'), version = version + 1
                WHERE id = ?
                """, result.version(), note, serviceId);
        if (result.ok()) {
            jdbc.update("""
                    UPDATE sys_service_instance
                    SET state = 'UP', last_checked_at = datetime('now'), last_latency_ms = ?,
                        last_note = ?, updated_at = datetime('now')
                    WHERE service_id = ? AND instance_key = ?
                    """, result.latencyMs(), note, serviceId, instanceKey);
            return;
        }
        // 近期心跳只能救回仍在 UP 的实例；显式 DOWN（如优雅停机上报）不得被探测失败改写回 UP
        String heartbeatRecent = "-" + ttlSeconds + " seconds";
        jdbc.update("""
                UPDATE sys_service_instance
                SET state = CASE WHEN state = 'UP'
                                  AND last_seen_at IS NOT NULL
                                  AND last_seen_at >= datetime('now', ?) THEN 'UP' ELSE 'DOWN' END,
                    last_checked_at = datetime('now'), last_latency_ms = ?,
                    last_note = ?, updated_at = datetime('now')
                WHERE service_id = ? AND instance_key = ?
                """, heartbeatRecent, result.latencyMs(), result.message(), serviceId, instanceKey);
    }

    private void upsertInstance(String serviceId, InstancePayload instance, String fallbackHealthUrl,
                                boolean seen) {
        String key = clean(instance.instanceKey());
        String host = clean(instance.host());
        Integer port = instance.port();
        if (key == null) {
            if (host == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "缺少 instanceKey");
            }
            key = serviceId + ":" + host + ":" + (port == null ? 0 : port);
        }
        String state = instance.state() == null ? "UP" : instance.state().toUpperCase();
        if (!List.of("UP", "DOWN", "DRAINING").contains(state)) {
            state = "UP";
        }
        String healthUrl = instance.healthUrl() == null || instance.healthUrl().isBlank()
                ? fallbackHealthUrl : instance.healthUrl();
        String lastSeen = seen ? "datetime('now')" : "NULL";
        String lastSeenUpdate = seen ? "datetime('now')" : "sys_service_instance.last_seen_at";
        jdbc.update("""
                INSERT INTO sys_service_instance(id, service_id, instance_key, host, port, zone,
                    version, health_url, started_at, last_seen_at, state, last_seen_source,
                    created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, datetime('now'), %s, ?, 'PASSIVE',
                        datetime('now'), datetime('now'))
                ON CONFLICT(service_id, instance_key) DO UPDATE SET
                    host = COALESCE(excluded.host, sys_service_instance.host),
                    port = COALESCE(excluded.port, sys_service_instance.port),
                    zone = COALESCE(excluded.zone, sys_service_instance.zone),
                    version = COALESCE(excluded.version, sys_service_instance.version),
                    health_url = COALESCE(excluded.health_url, sys_service_instance.health_url),
                    state = excluded.state,
                    last_seen_at = %s,
                    last_seen_source = 'PASSIVE',
                    updated_at = datetime('now')
                """.formatted(lastSeen, lastSeenUpdate),
                UUID.randomUUID().toString(), serviceId, key, host, port, instance.zone(),
                instance.version(), healthUrl, state);
    }

    private InstancePayload defaultInstance(String code, URI healthUri, String healthUrl) {
        int port = healthUri.getPort() > 0 ? healthUri.getPort()
                : "https".equalsIgnoreCase(healthUri.getScheme()) ? 443 : 80;
        return new InstancePayload(code + ":" + healthUri.getHost() + ":" + port,
                healthUri.getHost(), port, "default", null, healthUrl, "UP");
    }

    private Map<String, Object> resultView(String instanceKey, ServiceProbeClient.Result result) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("instanceKey", instanceKey);
        body.put("ok", result.ok());
        body.put("statusCode", result.statusCode());
        body.put("latencyMs", result.latencyMs());
        body.put("message", result.message());
        body.put("endpoint", result.endpoint());
        return body;
    }

    private String effectiveHealthUrl(Map<String, Object> service) {
        Object healthUrl = service.get("health_url");
        if (healthUrl != null && !String.valueOf(healthUrl).isBlank()) {
            return String.valueOf(healthUrl);
        }
        Object endpoint = service.get("endpoint");
        if (endpoint == null || String.valueOf(endpoint).isBlank()) {
            return null;
        }
        Object path = service.get("health_path");
        String suffix = path == null || String.valueOf(path).isBlank() ? "/" : String.valueOf(path);
        if (!suffix.startsWith("/")) {
            suffix = "/" + suffix;
        }
        return String.valueOf(endpoint) + suffix;
    }

    private String ensureApp(String code) {
        jdbc.update("""
                INSERT INTO sys_business_app(id, code, name, owner, tier, created_at)
                VALUES (?, ?, ?, 'platform', 'BUSINESS', datetime('now'))
                ON CONFLICT(code) DO UPDATE SET name = excluded.name
                """, UUID.randomUUID().toString(), code, code);
        return jdbc.queryForObject("SELECT id FROM sys_business_app WHERE code = ?", String.class, code);
    }

    private URI parseHealthUrl(String value) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少 healthUrl");
        }
        try {
            URI uri = URI.create(value.strip());
            if (uri.getHost() == null || uri.getScheme() == null
                    || !List.of("http", "https").contains(uri.getScheme().toLowerCase())) {
                throw new IllegalArgumentException("scheme");
            }
            return uri;
        } catch (RuntimeException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "healthUrl 必须是 http(s) 地址");
        }
    }

    private String clean(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
