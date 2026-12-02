package cn.sec.hn.lqedu.console.web;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import cn.sec.hn.lqedu.console.service.ServiceCatalog;
import cn.sec.hn.lqedu.console.service.ServiceDatasourceService;
import cn.sec.hn.lqedu.console.service.ServiceProbeClient;
import cn.sec.hn.lqedu.console.task.TaskService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/services")
public class ServiceController {

    public record HostRequest(String host) {
    }

    private final JdbcTemplate jdbc;
    private final ServiceProbeClient probes;
    private final ServiceDatasourceService datasources;
    private final TaskService tasks;
    private final AuditService audit;

    public ServiceController(JdbcTemplate jdbc, ServiceProbeClient probes,
                             ServiceDatasourceService datasources, TaskService tasks,
                             AuditService audit) {
        this.jdbc = jdbc;
        this.probes = probes;
        this.datasources = datasources;
        this.tasks = tasks;
        this.audit = audit;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, code, name, endpoint, protocol, port, health_path, description,
                       enabled, state, app_version, last_checked_at, last_note,
                       created_at, updated_at
                FROM sys_service WHERE code IS NOT NULL
                """);
        Map<String, Map<String, Object>> byCode = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            byCode.put(String.valueOf(row.get("code")), row);
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (ServiceCatalog.Entry entry : ServiceCatalog.ENTRIES) {
            Map<String, Object> row = byCode.get(entry.code());
            if (row != null) {
                result.add(view(row));
            }
        }
        return result;
    }

    @PutMapping("/{code}")
    public Map<String, Object> update(@PathVariable String code, @RequestBody HostRequest request,
                                      HttpServletRequest http) {
        ServiceCatalog.Entry entry = requireCatalog(code);
        Map<String, Object> before = getByCode(code);
        String host = normalizeHost(request == null ? null : request.host());
        String endpoint = probes.baseUrl(entry, host);
        int updated = jdbc.update("""
                UPDATE sys_service SET endpoint = ?, enabled = 1, state = 'UNKNOWN',
                       app_version = NULL, updated_at = datetime('now'), version = version + 1
                WHERE code = ?
                """, endpoint, code);
        if (updated == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "服务不存在");
        }
        tasks.createServiceProbeByCode(code);
        Map<String, Object> after = getByCode(code);
        audit.record(http, "SERVICE_UPDATE", "SERVICE", code, before, after);
        return after;
    }

    @PostMapping("/{code}/test")
    public Map<String, Object> test(@PathVariable String code, @RequestBody HostRequest request) {
        ServiceCatalog.Entry entry = requireCatalog(code);
        String host = normalizeHost(request == null ? null : request.host());
        ServiceProbeClient.Result result = probes.probe(entry, host);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", result.ok());
        body.put("statusCode", result.statusCode());
        body.put("version", result.version());
        body.put("latencyMs", result.latencyMs());
        body.put("message", result.message());
        body.put("endpoint", result.endpoint());
        return body;
    }

    private ServiceCatalog.Entry requireCatalog(String code) {
        return ServiceCatalog.find(code)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "服务不在平台目录中"));
    }

    private String normalizeHost(String value) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "请填写主机地址");
        }
        String host = value.strip();
        if (host.matches(".*[\\s/:].*")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "只填写域名、主机名或 IPv4，不要包含协议、路径或端口");
        }
        if (!host.matches("(?i)^[a-z0-9]([a-z0-9.-]*[a-z0-9])?$")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "主机地址格式不正确");
        }
        return host;
    }

    private Map<String, Object> getByCode(String code) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, code, name, endpoint, protocol, port, health_path, description,
                       enabled, state, app_version, last_checked_at, last_note,
                       created_at, updated_at
                FROM sys_service WHERE code = ?
                """, code);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "服务不存在");
        }
        return view(rows.get(0));
    }

    private Map<String, Object> view(Map<String, Object> row) {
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
        view.put("host", host);
        view.put("configured", host != null && !host.isBlank());
        Object code = row.get("code");
        view.put("datasources", code == null ? List.of() : datasources.summary(String.valueOf(code)));
        return view;
    }
}