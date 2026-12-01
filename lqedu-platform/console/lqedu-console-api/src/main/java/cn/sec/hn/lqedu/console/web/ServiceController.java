package cn.sec.hn.lqedu.console.web;

import cn.sec.hn.lqedu.common.error.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/services")
public class ServiceController {

    public record ServiceRequest(String name, String endpoint, String protocol,
                                 String healthPath, String description, Boolean enabled) {
    }

    private final JdbcTemplate jdbc;

    public ServiceController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return jdbc.queryForList("""
                SELECT id, name, endpoint, protocol, health_path, description, enabled,
                       state, last_checked_at, last_note, created_at, updated_at
                FROM sys_service ORDER BY created_at DESC
                """);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@RequestBody ServiceRequest request) {
        String id = UUID.randomUUID().toString();
        ServiceRequest normalized = normalize(request);
        jdbc.update("""
                INSERT INTO sys_service(id, name, endpoint, protocol, health_path, description,
                                        enabled, state, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'UNKNOWN', datetime('now'), datetime('now'), 0)
                """, id, normalized.name(), normalized.endpoint(), normalized.protocol(),
                normalized.healthPath(), normalized.description(), normalized.enabled() ? 1 : 0);
        return get(id);
    }

    @PutMapping("/{id}")
    public Map<String, Object> update(@PathVariable String id, @RequestBody ServiceRequest request) {
        Map<String, Object> existing = get(id);
        ServiceRequest normalized = normalize(new ServiceRequest(
                request.name() == null ? String.valueOf(existing.get("name")) : request.name(),
                request.endpoint() == null ? String.valueOf(existing.get("endpoint")) : request.endpoint(),
                request.protocol() == null ? String.valueOf(existing.get("protocol")) : request.protocol(),
                request.healthPath() == null ? String.valueOf(existing.get("health_path")) : request.healthPath(),
                request.description() == null ? (String) existing.get("description") : request.description(),
                request.enabled() == null ? ((Number) existing.get("enabled")).intValue() == 1 : request.enabled()));
        jdbc.update("""
                UPDATE sys_service SET name = ?, endpoint = ?, protocol = ?, health_path = ?,
                       description = ?, enabled = ?, updated_at = datetime('now'), version = version + 1
                WHERE id = ?
                """, normalized.name(), normalized.endpoint(), normalized.protocol(),
                normalized.healthPath(), normalized.description(), normalized.enabled() ? 1 : 0, id);
        return get(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        int rows = jdbc.update("DELETE FROM sys_service WHERE id = ?", id);
        if (rows == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "服务不存在");
        }
    }

    private Map<String, Object> get(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, name, endpoint, protocol, health_path, description, enabled,
                       state, last_checked_at, last_note, created_at, updated_at
                FROM sys_service WHERE id = ?
                """, id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "服务不存在");
        }
        return rows.get(0);
    }

    private ServiceRequest normalize(ServiceRequest request) {
        if (request.name() == null || request.name().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "服务名称不能为空");
        }
        if (request.endpoint() == null || request.endpoint().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "服务地址不能为空");
        }
        String protocol = request.protocol() == null || request.protocol().isBlank()
                ? "HTTP" : request.protocol().strip().toUpperCase(Locale.ROOT);
        if (!List.of("HTTP", "HTTPS", "WS", "WSS").contains(protocol)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "仅支持 HTTP/HTTPS/WS/WSS");
        }
        String endpoint = request.endpoint().strip();
        while (endpoint.endsWith("/")) {
            endpoint = endpoint.substring(0, endpoint.length() - 1);
        }
        // 允许直接填 IP:端口，按所选协议自动补全 scheme
        if (!endpoint.matches("(?i)^[a-z][a-z0-9+.-]*://[^\\s]+$")) {
            endpoint = protocol.toLowerCase(Locale.ROOT) + "://" + endpoint;
        }
        if (!endpoint.matches("(?i)^(https?|wss?)://[^\\s]+$")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "服务地址需为 IP:端口，或 http://、https://、ws://、wss:// 开头");
        }
        String healthPath = request.healthPath() == null || request.healthPath().isBlank()
                ? "/api/v1/ping" : request.healthPath().strip();
        return new ServiceRequest(request.name().strip(), endpoint, protocol, healthPath,
                request.description(), request.enabled() == null || request.enabled());
    }
}