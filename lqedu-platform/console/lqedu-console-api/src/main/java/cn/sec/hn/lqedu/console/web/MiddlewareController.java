package cn.sec.hn.lqedu.console.web;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import cn.sec.hn.lqedu.console.middleware.MiddlewareTelemetryService;
import cn.sec.hn.lqedu.console.security.SecretCodec;
import cn.sec.hn.lqedu.infrastructure.middleware.MiddlewareHealthService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/middleware")
public class MiddlewareController {

    public record MiddlewareRequest(String name, String kind, String endpoint, String username,
                                    String secret, String paramsJson, Boolean enabled) {
    }

    private static final List<String> KINDS = List.of("REDIS", "RABBITMQ", "S3", "OPENSTACK", "PVE");

    private final JdbcTemplate jdbc;
    private final SecretCodec secrets;
    private final MiddlewareHealthService healthService;
    private final AuditService audit;
    private final MiddlewareTelemetryService telemetryService;

    public MiddlewareController(JdbcTemplate jdbc, SecretCodec secrets,
                                MiddlewareHealthService healthService, AuditService audit) {
        this(jdbc, secrets, healthService, audit, null);
    }

    @Autowired
    public MiddlewareController(JdbcTemplate jdbc, SecretCodec secrets,
                                MiddlewareHealthService healthService, AuditService audit,
                                MiddlewareTelemetryService telemetryService) {
        this.jdbc = jdbc;
        this.secrets = secrets;
        this.healthService = healthService;
        this.audit = audit;
        this.telemetryService = telemetryService;
    }

    @GetMapping("/metrics")
    public Map<String, Object> metrics() {
        if (telemetryService == null) {
            return Map.of("redis", Map.of("online", false), "rabbitmq", Map.of("online", false), "history", List.of());
        }
        return telemetryService.collectAndRecord();
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return jdbc.queryForList("""
                SELECT id, name, kind, endpoint, username, params_json, enabled,
                       state, last_checked_at, last_note,
                       (secret_cipher IS NOT NULL) AS has_secret, created_at, updated_at
                FROM sys_infra ORDER BY kind, name
                """);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@RequestBody MiddlewareRequest request, HttpServletRequest http) {
        MiddlewareRequest normalized = normalize(request);
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO sys_infra(id, kind, name, endpoint, params_json, username, secret_cipher,
                                      verify_tls, enabled, state, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?, 'UNKNOWN', datetime('now'), datetime('now'), 0)
                """, id, normalized.kind(), normalized.name(), normalized.endpoint(),
                normalized.paramsJson(), normalized.username(), secrets.encrypt(normalized.secret()),
                normalized.enabled() ? 1 : 0);
        Map<String, Object> created = get(id);
        audit.record(http, "MIDDLEWARE_CREATE", "MIDDLEWARE", id, null, safe(created));
        return created;
    }

    @PutMapping("/{id}")
    public Map<String, Object> update(@PathVariable String id, @RequestBody MiddlewareRequest request,
                                      HttpServletRequest http) {
        Map<String, Object> existing = get(id);
        Map<String, Object> before = safe(existing);
        MiddlewareRequest merged = new MiddlewareRequest(
                request.name() == null ? String.valueOf(existing.get("name")) : request.name(),
                request.kind() == null ? String.valueOf(existing.get("kind")) : request.kind(),
                request.endpoint() == null ? String.valueOf(existing.get("endpoint")) : request.endpoint(),
                request.username() == null ? (String) existing.get("username") : request.username(),
                request.secret(),
                request.paramsJson() == null ? (String) existing.get("params_json") : request.paramsJson(),
                request.enabled() == null ? ((Number) existing.get("enabled")).intValue() == 1 : request.enabled());
        MiddlewareRequest normalized = normalize(merged);

        String secretCipher;
        if (request.secret() == null || request.secret().isBlank()) {
            List<String> stored = jdbc.queryForList(
                    "SELECT secret_cipher FROM sys_infra WHERE id = ?", String.class, id);
            secretCipher = stored.isEmpty() ? null : stored.get(0);
        } else {
            secretCipher = secrets.encrypt(request.secret());
        }
        jdbc.update("""
                UPDATE sys_infra SET name = ?, kind = ?, endpoint = ?, username = ?,
                       secret_cipher = ?, params_json = ?, enabled = ?,
                       updated_at = datetime('now'), version = version + 1
                WHERE id = ?
                """, normalized.name(), normalized.kind(), normalized.endpoint(), normalized.username(),
                secretCipher, normalized.paramsJson(), normalized.enabled() ? 1 : 0, id);
        Map<String, Object> after = get(id);
        audit.record(http, "MIDDLEWARE_UPDATE", "MIDDLEWARE", id, before, safe(after));
        return after;
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id, HttpServletRequest http) {
        Map<String, Object> before = safe(get(id));
        int rows = jdbc.update("DELETE FROM sys_infra WHERE id = ?", id);
        if (rows == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "中间件不存在");
        }
        audit.record(http, "MIDDLEWARE_DELETE", "MIDDLEWARE", id, before, null);
    }

    @PostMapping("/{id}/probe")
    public Map<String, Object> probe(@PathVariable String id) {
        Map<String, Object> row = getRaw(id);
        try {
            String note = healthService.probe(row);
            jdbc.update("""
                    UPDATE sys_infra SET state = 'UP', last_checked_at = datetime('now'),
                           last_note = ?, updated_at = datetime('now') WHERE id = ?
                    """, note, id);
            return Map.of("ok", true, "note", note);
        } catch (Exception e) {
            String note = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            jdbc.update("""
                    UPDATE sys_infra SET state = 'DOWN', last_checked_at = datetime('now'),
                           last_note = ?, updated_at = datetime('now') WHERE id = ?
                    """, note, id);
            return Map.of("ok", false, "note", note);
        }
    }

    private Map<String, Object> safe(Map<String, Object> row) {
        Map<String, Object> copy = new LinkedHashMap<>(row);
        copy.remove("secret_cipher");
        return copy;
    }

    private Map<String, Object> get(String id) {
        Map<String, Object> row = getRaw(id);
        row.put("has_secret", row.remove("secret_cipher") != null);
        return row;
    }

    private Map<String, Object> getRaw(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM sys_infra WHERE id = ?", id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "中间件不存在");
        }
        return rows.get(0);
    }

    private MiddlewareRequest normalize(MiddlewareRequest request) {
        if (request.name() == null || request.name().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "中间件名称不能为空");
        }
        String kind = request.kind() == null ? "" : request.kind().toUpperCase(Locale.ROOT);
        if (!KINDS.contains(kind)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "中间件类型不合法");
        }
        if (request.endpoint() == null || request.endpoint().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "中间件地址不能为空");
        }
        return new MiddlewareRequest(request.name().strip(), kind, request.endpoint().strip(),
                trim(request.username()), request.secret(), trim(request.paramsJson()),
                request.enabled() == null || request.enabled());
    }

    private String trim(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}