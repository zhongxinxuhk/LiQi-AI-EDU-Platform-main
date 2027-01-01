package cn.sec.hn.lqedu.console.registry;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.service.ServiceCatalog;
import cn.sec.hn.lqedu.console.service.ServiceDatasourceService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 服务目录读取模型：契约 + 实例概要 + 数据源分配。
 * 写路径由 {@link RegistryService} 与 ServiceController 负责。
 */
@Component
public class ServiceDirectory {

    public static final String SERVICE_COLUMNS = """
            id, code, name, endpoint, protocol, port, health_path, description,
            enabled, state, app_version, last_checked_at, last_note,
            created_at, updated_at, version, app_id, domain, tier, owner,
            git_sha, build_time, api_prefix, openapi_url, health_url,
            metrics_url, event_topics, manifest_json, drift_state, lifecycle,
            registered_at, auth_type, auth_username, auth_secret_cipher, auth_header,
            address_source, internal_endpoint
            """;

    private final JdbcTemplate jdbc;
    private final ServiceDatasourceService datasources;

    public ServiceDirectory(JdbcTemplate jdbc, ServiceDatasourceService datasources) {
        this.jdbc = jdbc;
        this.datasources = datasources;
    }

    public List<Map<String, Object>> list() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT " + SERVICE_COLUMNS + " FROM sys_service WHERE code IS NOT NULL");
        Map<String, Integer> order = new LinkedHashMap<>();
        for (int i = 0; i < ServiceCatalog.ENTRIES.size(); i++) {
            order.put(ServiceCatalog.ENTRIES.get(i).code(), i);
        }
        rows.sort(Comparator
                .comparingInt((Map<String, Object> row) -> order.getOrDefault(
                        String.valueOf(row.get("code")), 10_000))
                .thenComparing(row -> String.valueOf(row.get("code"))));
        List<Map<String, Object>> result = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            result.add(view(row));
        }
        return result;
    }

    public Map<String, Object> getByCode(String code) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT " + SERVICE_COLUMNS + " FROM sys_service WHERE code = ?", code);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "服务不存在");
        }
        return view(rows.get(0));
    }

    public Map<String, Object> findRow(String code) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT " + SERVICE_COLUMNS + " FROM sys_service WHERE code = ?", code);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Map<String, Object> view(Map<String, Object> row) {
        Map<String, Object> view = new LinkedHashMap<>(row);
        Object endpoint = row.get("endpoint");
        String host = null;
        if (endpoint != null && !String.valueOf(endpoint).isBlank()) {
            try {
                host = URI.create(String.valueOf(endpoint)).getHost();
            } catch (RuntimeException ignored) {
                host = null;
            }
        }
        if (host == null && row.get("health_url") != null) {
            try {
                host = URI.create(String.valueOf(row.get("health_url"))).getHost();
            } catch (RuntimeException ignored) {
                host = null;
            }
        }
        view.put("host", host);
        view.put("configured", host != null && !host.isBlank());
        Object secretCipher = view.remove("auth_secret_cipher");
        view.put("has_auth_secret", secretCipher != null && !String.valueOf(secretCipher).isBlank());
        Object authType = view.get("auth_type");
        if (authType == null || String.valueOf(authType).isBlank()) {
            view.put("auth_type", "NONE");
        }
        Object addrSource = view.get("address_source");
        if (addrSource == null || String.valueOf(addrSource).isBlank()) {
            view.put("address_source", "AUTO");
        }
        Object code = row.get("code");
        view.put("datasources", code == null ? List.of() : datasources.summary(String.valueOf(code)));
        view.putAll(instanceSummary(String.valueOf(row.get("id"))));
        return view;
    }

    public Map<String, Object> instanceSummary(String serviceId) {
        Map<String, Object> counts = jdbc.queryForMap("""
                SELECT COUNT(*) AS instance_count,
                       COALESCE(SUM(CASE WHEN state = 'UP' THEN 1 ELSE 0 END), 0) AS instance_up,
                       COALESCE(SUM(CASE WHEN state = 'DOWN' THEN 1 ELSE 0 END), 0) AS instance_down,
                       MAX(last_seen_at) AS last_seen_at
                FROM sys_service_instance WHERE service_id = ?
                """, serviceId);
        int up = number(counts.get("instance_up"));
        int down = number(counts.get("instance_down"));
        counts.put("health_state", up > 0 ? "UP" : down > 0 ? "DOWN" : "UNKNOWN");
        return counts;
    }

    public List<Map<String, Object>> instances(String serviceId) {
        return jdbc.queryForList("""
                SELECT id, service_id, instance_key, host, port, zone, version,
                       nacos_group, started_at, last_seen_at, state, health_url,
                       last_checked_at, last_latency_ms, last_note, last_seen_source,
                       created_at, updated_at
                FROM sys_service_instance
                WHERE service_id = ?
                ORDER BY state = 'UP' DESC, instance_key
                """, serviceId);
    }

    private int number(Object value) {
        return value instanceof Number number ? number.intValue() : 0;
    }
}
