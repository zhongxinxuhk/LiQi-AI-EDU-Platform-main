package cn.sec.hn.lqedu.console.web;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import cn.sec.hn.lqedu.console.security.SecretCodec;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.DataIntegrityViolationException;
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
import java.util.Set;
import java.util.UUID;

/**
 * 逻辑数据源的物理主备节点管理（TD §5.3.1 / §5.3.6 / ACR-3 / ACR-5）。
 */
@RestController
@RequestMapping("/api/v1/datasources/{datasourceId}/nodes")
public class DatasourceNodeController {

    public record NodeRequest(String role, String host, Integer port, String databaseName,
                              String username, String password, Integer weight,
                              Boolean enabled, String extraParams) {
    }

    private static final Set<String> ROLES = Set.of("PRIMARY", "STANDBY");

    private final JdbcTemplate jdbc;
    private final SecretCodec secrets;
    private final AuditService audit;

    public DatasourceNodeController(JdbcTemplate jdbc, SecretCodec secrets, AuditService audit) {
        this.jdbc = jdbc;
        this.secrets = secrets;
        this.audit = audit;
    }

    @GetMapping
    public List<Map<String, Object>> list(@PathVariable String datasourceId) {
        requireDatasource(datasourceId);
        return jdbc.queryForList("""
                SELECT id, datasource_id, role, host, port, database_name, username,
                       (secret_id IS NOT NULL) AS has_password, extra_params, weight,
                       enabled, state, lag_seconds, last_seen_at, created_at, updated_at
                FROM sys_datasource_node
                WHERE datasource_id = ?
                ORDER BY CASE role WHEN 'PRIMARY' THEN 0 ELSE 1 END, created_at
                """, datasourceId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@PathVariable String datasourceId,
                                      @RequestBody NodeRequest request,
                                      HttpServletRequest http) {
        Map<String, Object> ds = requireDatasource(datasourceId);
        requireUnlocked(ds, "新增节点");
        String role = normalizeRole(request.role());
        validateEndpoint(request.host(), request.port(), request.databaseName(), request.username());
        boolean enabled = request.enabled() == null || request.enabled();
        int weight = request.weight() == null ? ("PRIMARY".equals(role) ? 100 : 100) : Math.max(0, request.weight());
        if (!enabled) {
            weight = 0;
        }
        if ("PRIMARY".equals(role) && enabled) {
            ensureNoEnabledPrimary(datasourceId, null);
        }

        String secretId = UUID.randomUUID().toString();
        String cipher = secrets.encrypt(request.password() == null ? "" : request.password());
        jdbc.update("""
                INSERT INTO sys_secret(id, cipher_text, key_version, aad, created_at)
                VALUES (?, ?, ?, ?, datetime('now'))
                """, secretId, cipher == null ? "" : cipher, secrets.currentKeyVersion(),
                datasourceId + ":node");

        String nodeId = UUID.randomUUID().toString();
        try {
            jdbc.update("""
                    INSERT INTO sys_datasource_node(id, datasource_id, role, host, port,
                                                    database_name, username, secret_id, extra_params,
                                                    weight, enabled, state, created_at, updated_at, version)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'UNKNOWN', datetime('now'), datetime('now'), 0)
                    """, nodeId, datasourceId, role, request.host().strip(), request.port(),
                    request.databaseName().strip(), request.username().strip(), secretId,
                    trim(request.extraParams()), weight, enabled ? 1 : 0);
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "同一数据源仅允许一个启用中的 PRIMARY 主节点（SYS-1005）");
        }
        Map<String, Object> created = get(datasourceId, nodeId);
        audit.record(http, "DATASOURCE_NODE_CREATE", "DATASOURCE_NODE", nodeId, null, created);
        return created;
    }

    @PutMapping("/{nodeId}")
    public Map<String, Object> update(@PathVariable String datasourceId,
                                      @PathVariable String nodeId,
                                      @RequestBody NodeRequest request,
                                      HttpServletRequest http) {
        Map<String, Object> ds = requireDatasource(datasourceId);
        requireUnlocked(ds, "修改节点");
        Map<String, Object> existing = get(datasourceId, nodeId);
        String role = request.role() == null ? String.valueOf(existing.get("role")) : normalizeRole(request.role());
        String host = request.host() == null ? String.valueOf(existing.get("host")) : request.host();
        Integer port = request.port() == null ? ((Number) existing.get("port")).intValue() : request.port();
        String db = request.databaseName() == null ? String.valueOf(existing.get("database_name")) : request.databaseName();
        String username = request.username() == null ? String.valueOf(existing.get("username")) : request.username();
        validateEndpoint(host, port, db, username);

        boolean enabled = request.enabled() == null
                ? ((Number) existing.get("enabled")).intValue() == 1
                : request.enabled();
        int weight = request.weight() == null
                ? ((Number) existing.get("weight")).intValue()
                : Math.max(0, request.weight());
        if (!enabled) {
            if ("PRIMARY".equals(role)) {
                throw new ApiException(HttpStatus.CONFLICT,
                        "禁止直接禁用主库 PRIMARY 节点，请先走主备切换工单（SYS-1005）");
            }
            weight = 0;
        }
        if ("PRIMARY".equals(role) && enabled) {
            ensureNoEnabledPrimary(datasourceId, nodeId);
        }

        if (request.password() != null && !request.password().isBlank()) {
            List<String> secretIds = jdbc.queryForList(
                    "SELECT secret_id FROM sys_datasource_node WHERE id = ?", String.class, nodeId);
            if (!secretIds.isEmpty()) {
                jdbc.update("""
                        UPDATE sys_secret SET cipher_text = ?, key_version = ?, rotated_at = datetime('now')
                        WHERE id = ?
                        """, secrets.encrypt(request.password()), secrets.currentKeyVersion(), secretIds.get(0));
            }
        }

        try {
            jdbc.update("""
                    UPDATE sys_datasource_node
                       SET role = ?, host = ?, port = ?, database_name = ?, username = ?,
                           extra_params = ?, weight = ?, enabled = ?,
                           updated_at = datetime('now'), version = version + 1
                     WHERE id = ? AND datasource_id = ?
                    """, role, host.strip(), port, db.strip(), username.strip(),
                    request.extraParams() == null ? existing.get("extra_params") : trim(request.extraParams()),
                    weight, enabled ? 1 : 0, nodeId, datasourceId);
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "同一数据源仅允许一个启用中的 PRIMARY 主节点（SYS-1005）");
        }
        Map<String, Object> after = get(datasourceId, nodeId);
        audit.record(http, "DATASOURCE_NODE_UPDATE", "DATASOURCE_NODE", nodeId, existing, after);
        return after;
    }

    @PostMapping("/{nodeId}/enable")
    public Map<String, Object> enable(@PathVariable String datasourceId,
                                      @PathVariable String nodeId,
                                      HttpServletRequest http) {
        Map<String, Object> ds = requireDatasource(datasourceId);
        requireUnlocked(ds, "启用节点");
        Map<String, Object> existing = get(datasourceId, nodeId);
        if ("PRIMARY".equals(existing.get("role"))) {
            ensureNoEnabledPrimary(datasourceId, nodeId);
        }
        int currentWeight = ((Number) existing.get("weight")).intValue();
        int nextWeight = currentWeight > 0 ? currentWeight : 100;
        jdbc.update("""
                UPDATE sys_datasource_node
                   SET enabled = 1, weight = ?, updated_at = datetime('now'), version = version + 1
                 WHERE id = ? AND datasource_id = ?
                """, nextWeight, nodeId, datasourceId);
        Map<String, Object> after = get(datasourceId, nodeId);
        audit.record(http, "DATASOURCE_NODE_ENABLE", "DATASOURCE_NODE", nodeId, existing, after);
        return after;
    }

    @PostMapping("/{nodeId}/disable")
    public Map<String, Object> disable(@PathVariable String datasourceId,
                                       @PathVariable String nodeId,
                                       HttpServletRequest http) {
        Map<String, Object> ds = requireDatasource(datasourceId);
        requireUnlocked(ds, "禁用节点");
        Map<String, Object> existing = get(datasourceId, nodeId);
        if ("PRIMARY".equals(String.valueOf(existing.get("role")))) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "禁止禁用主库 PRIMARY 节点，请先执行主备切换（SYS-1005）");
        }
        jdbc.update("""
                UPDATE sys_datasource_node
                   SET enabled = 0, weight = 0, updated_at = datetime('now'), version = version + 1
                 WHERE id = ? AND datasource_id = ?
                """, nodeId, datasourceId);
        Map<String, Object> after = get(datasourceId, nodeId);
        audit.record(http, "DATASOURCE_NODE_DISABLE", "DATASOURCE_NODE", nodeId, existing, after);
        return after;
    }

    @DeleteMapping("/{nodeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String datasourceId,
                       @PathVariable String nodeId,
                       HttpServletRequest http) {
        Map<String, Object> ds = requireDatasource(datasourceId);
        requireUnlocked(ds, "删除节点");
        Map<String, Object> existing = get(datasourceId, nodeId);
        if ("PRIMARY".equals(String.valueOf(existing.get("role")))) {
            Integer standbyCount = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM sys_datasource_node
                     WHERE datasource_id = ? AND role = 'STANDBY' AND enabled = 1
                    """, Integer.class, datasourceId);
            if (standbyCount != null && standbyCount > 0) {
                throw new ApiException(HttpStatus.CONFLICT,
                        "存在启用中的备库节点，禁止直接删除主库节点（SYS-1005）");
            }
        }
        jdbc.update("DELETE FROM sys_datasource_node WHERE id = ? AND datasource_id = ?", nodeId, datasourceId);
        audit.record(http, "DATASOURCE_NODE_DELETE", "DATASOURCE_NODE", nodeId, existing, null);
    }

    private void ensureNoEnabledPrimary(String datasourceId, String excludeNodeId) {
        Integer count = excludeNodeId == null
                ? jdbc.queryForObject("""
                        SELECT COUNT(*) FROM sys_datasource_node
                         WHERE datasource_id = ? AND role = 'PRIMARY' AND enabled = 1
                        """, Integer.class, datasourceId)
                : jdbc.queryForObject("""
                        SELECT COUNT(*) FROM sys_datasource_node
                         WHERE datasource_id = ? AND role = 'PRIMARY' AND enabled = 1 AND id <> ?
                        """, Integer.class, datasourceId, excludeNodeId);
        if (count != null && count > 0) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "同一逻辑数据源仅允许配置一个启用的 PRIMARY 主库节点（SYS-1005）");
        }
    }

    private Map<String, Object> requireDatasource(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, name, engine, state, locked FROM sys_datasource WHERE id = ?", id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "数据源不存在");
        }
        return rows.get(0);
    }

    private void requireUnlocked(Map<String, Object> ds, String action) {
        Object locked = ds.get("locked");
        if (locked instanceof Number n && n.intValue() == 1) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "数据源已锁定，不能" + action + "；请先通过审批解锁（SYS-1003）");
        }
    }

    private Map<String, Object> get(String datasourceId, String nodeId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, datasource_id, role, host, port, database_name, username,
                       (secret_id IS NOT NULL) AS has_password, extra_params, weight,
                       enabled, state, lag_seconds, last_seen_at, created_at, updated_at
                FROM sys_datasource_node WHERE id = ? AND datasource_id = ?
                """, nodeId, datasourceId);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "数据源物理节点不存在");
        }
        return new LinkedHashMap<>(rows.get(0));
    }

    private String normalizeRole(String role) {
        String normalized = role == null ? "" : role.trim().toUpperCase(Locale.ROOT);
        if (!ROLES.contains(normalized)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "节点角色必须为 PRIMARY 或 STANDBY");
        }
        return normalized;
    }

    private void validateEndpoint(String host, Integer port, String db, String username) {
        if (host == null || host.isBlank() || port == null || port <= 0
                || db == null || db.isBlank() || username == null || username.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "节点主机、端口、库名与用户名不能为空");
        }
    }

    private String trim(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
