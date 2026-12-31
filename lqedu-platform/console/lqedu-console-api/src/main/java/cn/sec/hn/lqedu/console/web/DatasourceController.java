package cn.sec.hn.lqedu.console.web;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import cn.sec.hn.lqedu.console.security.SecretCodec;
import cn.sec.hn.lqedu.console.task.TaskService;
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

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/datasources")
public class DatasourceController {

    public record DatasourceRequest(String name, String role, String engine, String host,
                                    Integer port, String databaseName, String username,
                                    String password, String defaultSchema, Integer poolMin,
                                    Integer poolMax, String state) {
    }

    public record DatasourceTestRequest(String id, String engine, String host, Integer port,
                                        String databaseName, String username, String password) {
    }

    public record LifecycleRequest(String reason, Boolean confirm) {
    }

    private static final List<String> ROLES = List.of("BUSINESS", "LOG", "SCHED", "OBSERVABILITY");
    private static final List<String> ENGINES = List.of("POSTGRESQL", "KINGBASE", "MYSQL", "CLICKHOUSE");
    private static final List<String> STATES = List.of("DRAFT", "ACTIVE", "DISABLED", "MAINTENANCE");

    private final JdbcTemplate jdbc;
    private final SecretCodec secrets;
    private final TaskService tasks;
    private final AuditService audit;

    public DatasourceController(JdbcTemplate jdbc, SecretCodec secrets, TaskService tasks,
                                AuditService audit) {
        this.jdbc = jdbc;
        this.secrets = secrets;
        this.tasks = tasks;
        this.audit = audit;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return jdbc.queryForList("""
                SELECT id, name, role, engine, state, locked, locked_at, locked_by, lock_reason,
                       host, port, database_name, username,
                       (password_cipher IS NOT NULL) AS has_password,
                       default_schema, pool_min, pool_max, last_tested_at, last_test_ok,
                       last_test_note, created_at, updated_at
                FROM sys_datasource ORDER BY name
                """);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@RequestBody DatasourceRequest request, HttpServletRequest http) {
        DatasourceRequest normalized = normalize(request, request.state() == null ? "DRAFT" : request.state());
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO sys_datasource(id, name, role, engine, state, locked, host, port,
                                           database_name, username, password_cipher, default_schema,
                                           pool_min, pool_max, created_by, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, 0, ?, ?, ?, ?, ?, ?, ?, ?, 'console',
                        datetime('now'), datetime('now'), 0)
                """, id, normalized.name(), normalized.role(), normalized.engine(), normalized.state(),
                normalized.host(), normalized.port(), normalized.databaseName(), normalized.username(),
                secrets.encrypt(normalized.password()), normalized.defaultSchema(),
                normalized.poolMin(), normalized.poolMax());
        Map<String, Object> created = get(id);
        audit.record(http, "DATASOURCE_CREATE", "DATASOURCE", id, null, safe(created));
        return created;
    }

    @PutMapping("/{id}")
    public Map<String, Object> update(@PathVariable String id, @RequestBody DatasourceRequest request,
                                      HttpServletRequest http) {
        Map<String, Object> existing = get(id);
        requireUnlocked(existing, "修改");
        Map<String, Object> before = safe(existing);
        DatasourceRequest normalized = normalize(new DatasourceRequest(
                request.name() == null ? String.valueOf(existing.get("name")) : request.name(),
                request.role() == null ? String.valueOf(existing.get("role")) : request.role(),
                request.engine() == null ? String.valueOf(existing.get("engine")) : request.engine(),
                request.host() == null ? (String) existing.get("host") : request.host(),
                request.port() == null ? asInteger(existing.get("port")) : request.port(),
                request.databaseName() == null ? (String) existing.get("database_name") : request.databaseName(),
                request.username() == null ? (String) existing.get("username") : request.username(),
                request.password(),
                request.defaultSchema() == null ? (String) existing.get("default_schema") : request.defaultSchema(),
                request.poolMin() == null ? asInteger(existing.get("pool_min")) : request.poolMin(),
                request.poolMax() == null ? asInteger(existing.get("pool_max")) : request.poolMax(),
                request.state() == null ? String.valueOf(existing.get("state")) : request.state()),
                request.state() == null ? String.valueOf(existing.get("state")) : request.state());

        String passwordCipher;
        if (request.password() == null || request.password().isBlank()) {
            List<String> stored = jdbc.queryForList(
                    "SELECT password_cipher FROM sys_datasource WHERE id = ?", String.class, id);
            passwordCipher = stored.isEmpty() ? null : stored.get(0);
        } else {
            passwordCipher = secrets.encrypt(request.password());
        }
        jdbc.update("""
                UPDATE sys_datasource SET name = ?, role = ?, engine = ?, state = ?, host = ?, port = ?,
                       database_name = ?, username = ?, password_cipher = ?, default_schema = ?,
                       pool_min = ?, pool_max = ?, updated_at = datetime('now'), version = version + 1
                WHERE id = ?
                """, normalized.name(), normalized.role(), normalized.engine(), normalized.state(),
                normalized.host(), normalized.port(), normalized.databaseName(), normalized.username(),
                passwordCipher, normalized.defaultSchema(), normalized.poolMin(), normalized.poolMax(), id);
        Map<String, Object> after = get(id);
        audit.record(http, "DATASOURCE_UPDATE", "DATASOURCE", id, before, safe(after));
        return after;
    }

    @PostMapping("/{id}/enable")
    public Map<String, Object> enable(@PathVariable String id, HttpServletRequest http) {
        return changeState(id, "ACTIVE", http);
    }

    @PostMapping("/{id}/disable")
    public Map<String, Object> disable(@PathVariable String id,
                                       @RequestBody(required = false) LifecycleRequest request,
                                       HttpServletRequest http) {
        Map<String, Object> existing = get(id);
        requireUnlocked(existing, "禁用");
        if ("DISABLED".equals(String.valueOf(existing.get("state")))) {
            return existing;
        }
        boolean confirm = request != null && Boolean.TRUE.equals(request.confirm());
        String reason = request == null ? null : trim(request.reason());
        Integer runningMigrations = jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_task
                 WHERE type = 'MIGRATE_DATASOURCE' AND state = 'RUNNING'
                   AND payload_json LIKE ?
                """, Integer.class, "%" + id + "%");
        if (runningMigrations != null && runningMigrations > 0) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "存在运行中的迁移任务，禁止禁用数据源（SYS-1004）");
        }
        Integer activeBindings = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_datasource_binding WHERE datasource_id = ? AND enabled = 1",
                Integer.class, id);
        if (activeBindings != null && activeBindings > 0) {
            if (!confirm) {
                throw new ApiException(HttpStatus.CONFLICT,
                        "数据源仍被服务绑定，需确认后才能禁用");
            }
            if (reason == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "禁用仍被服务绑定的数据源必须填写原因");
            }
        }
        Map<String, Object> before = safe(existing);
        jdbc.update("""
                UPDATE sys_datasource SET state = 'DISABLED', updated_at = datetime('now'),
                       version = version + 1
                WHERE id = ?
                """, id);
        Map<String, Object> after = get(id);
        Map<String, Object> auditAfter = new LinkedHashMap<>(safe(after));
        if (reason != null) {
            auditAfter.put("reason", reason);
        }
        audit.record(http, "DATASOURCE_DISABLE", "DATASOURCE", id, before, auditAfter);
        return after;
    }

    @PostMapping("/{id}/lock")
    public Map<String, Object> lock(@PathVariable String id,
                                    @RequestBody(required = false) LifecycleRequest request,
                                    HttpServletRequest http) {
        Map<String, Object> existing = get(id);
        if (number(existing.get("locked")) == 1) {
            return existing;
        }
        if (!"ACTIVE".equals(String.valueOf(existing.get("state")))) {
            throw new ApiException(HttpStatus.CONFLICT, "只有启用状态的数据源可以锁定");
        }
        String reason = request == null ? null : trim(request.reason());
        if (reason == null) {
            reason = "手动锁定";
        }
        Map<String, Object> before = safe(existing);
        jdbc.update("""
                UPDATE sys_datasource SET locked = 1, locked_at = datetime('now'),
                       locked_by = ?, lock_reason = ?, updated_at = datetime('now'),
                       version = version + 1
                WHERE id = ?
                """, actor(http), reason, id);
        Map<String, Object> after = get(id);
        audit.record(http, "DATASOURCE_LOCK", "DATASOURCE", id, before, safe(after));
        return after;
    }

    @PostMapping("/{id}/unlock")
    public Map<String, Object> unlock(@PathVariable String id, HttpServletRequest http) {
        requireApprover(http);
        Map<String, Object> existing = get(id);
        if (number(existing.get("locked")) != 1) {
            return existing;
        }
        Map<String, Object> before = safe(existing);
        jdbc.update("""
                UPDATE sys_datasource SET locked = 0, locked_at = NULL, locked_by = NULL,
                       lock_reason = NULL, updated_at = datetime('now'), version = version + 1
                WHERE id = ?
                """, id);
        Map<String, Object> after = get(id);
        audit.record(http, "DATASOURCE_UNLOCK", "DATASOURCE", id, before, safe(after));
        return after;
    }

    @PostMapping("/test")
    public Map<String, Object> testConnection(@RequestBody DatasourceTestRequest request) {
        String engine = request.engine() == null ? "" : request.engine().toUpperCase(Locale.ROOT);
        if (!ENGINES.contains(engine)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "数据库类型不合法");
        }
        if (request.host() == null || request.host().isBlank()
                || request.databaseName() == null || request.databaseName().isBlank()
                || request.username() == null || request.username().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "测试连接缺少主机、库名或用户名");
        }
        int port = request.port() == null ? defaultPort(engine) : request.port();
        String password = request.password();
        if ((password == null || password.isBlank()) && request.id() != null && !request.id().isBlank()) {
            List<String> stored = jdbc.queryForList(
                    "SELECT password_cipher FROM sys_datasource WHERE id = ?", String.class, request.id());
            if (!stored.isEmpty()) {
                password = secrets.decrypt(stored.get(0));
            }
        }

        String target = request.host().strip() + ":" + port + "/" + request.databaseName().strip();
        String url = switch (engine) {
            case "POSTGRESQL" -> "jdbc:postgresql://" + target;
            case "KINGBASE" -> "jdbc:kingbase8://" + target;
            case "MYSQL" -> "jdbc:mysql://" + target + "?connectTimeout=5000&socketTimeout=5000";
            case "CLICKHOUSE" -> "jdbc:clickhouse://" + target + "?connect_timeout=5000";
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, "数据库类型不合法");
        };
        Properties properties = new Properties();
        properties.setProperty("user", request.username().strip());
        properties.setProperty("password", password == null ? "" : password);

        DriverManager.setLoginTimeout(5);
        long start = System.nanoTime();
        try (Connection connection = DriverManager.getConnection(url, properties)) {
            DatabaseMetaData meta = connection.getMetaData();
            verifyQuery(connection);
            long latency = (System.nanoTime() - start) / 1_000_000;
            String version = meta.getDatabaseProductName() + " " + meta.getDatabaseProductVersion();
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("ok", true);
            result.put("message", version + " · " + latency + "ms · 查询正常");
            result.put("version", version);
            result.put("latencyMs", latency);
            return result;
        } catch (Exception exception) {
            long latency = (System.nanoTime() - start) / 1_000_000;
            String note = exception.getMessage() == null
                    ? exception.getClass().getSimpleName() : exception.getMessage();
            if (note.length() > 400) {
                note = note.substring(0, 400);
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("ok", false);
            result.put("message", note);
            result.put("latencyMs", latency);
            return result;
        }
    }

    @PostMapping("/{id}/test")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> test(@PathVariable String id) {
        return tasks.createDatasourceProbe(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id, HttpServletRequest http) {
        Map<String, Object> existing = get(id);
        requireUnlocked(existing, "删除");
        Map<String, Object> before = safe(existing);
        Integer runningMigrations = jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_task
                 WHERE type = 'MIGRATE_DATASOURCE' AND state = 'RUNNING'
                   AND payload_json LIKE ?
                """, Integer.class, "%" + id + "%");
        if (runningMigrations != null && runningMigrations > 0) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "存在运行中的迁移任务，禁止禁用数据源（SYS-1004）");
        }
        Integer activeBindings = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_datasource_binding WHERE datasource_id = ? AND enabled = 1",
                Integer.class, id);
        if (activeBindings != null && activeBindings > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "数据源仍被服务绑定，先解除绑定再删除");
        }
        // 已解除绑定的历史行只保留审计价值，不应阻止数据源回收。
        jdbc.update("DELETE FROM sys_datasource_binding WHERE datasource_id = ? AND enabled = 0", id);
        try {
            int rows = jdbc.update("DELETE FROM sys_datasource WHERE id = ?", id);
            if (rows == 0) {
                throw new ApiException(HttpStatus.NOT_FOUND, "数据源不存在");
            }
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(HttpStatus.CONFLICT, "数据源仍被服务绑定，先解除绑定再删除");
        }
        audit.record(http, "DATASOURCE_DELETE", "DATASOURCE", id, before, null);
    }

    private Map<String, Object> safe(Map<String, Object> row) {
        Map<String, Object> copy = new LinkedHashMap<>(row);
        copy.remove("password_cipher");
        return copy;
    }

    private Map<String, Object> get(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, name, role, engine, state, locked, locked_at, locked_by, lock_reason,
                       host, port, database_name, username, password_cipher, default_schema,
                       pool_min, pool_max, last_tested_at, last_test_ok, created_at, updated_at
                FROM sys_datasource WHERE id = ?
                """, id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "数据源不存在");
        }
        Map<String, Object> row = rows.get(0);
        row.put("has_password", row.remove("password_cipher") != null);
        return row;
    }

    private Map<String, Object> changeState(String id, String state, HttpServletRequest http) {
        Map<String, Object> existing = get(id);
        requireUnlocked(existing, "启用");
        if (state.equals(String.valueOf(existing.get("state")))) {
            return existing;
        }
        if ("ACTIVE".equals(state)) {
            requireConnection(existing);
        }
        Map<String, Object> before = safe(existing);
        jdbc.update("""
                UPDATE sys_datasource SET state = ?, updated_at = datetime('now'),
                       version = version + 1
                WHERE id = ?
                """, state, id);
        Map<String, Object> after = get(id);
        audit.record(http, "ACTIVE".equals(state) ? "DATASOURCE_ENABLE" : "DATASOURCE_DISABLE",
                "DATASOURCE", id, before, safe(after));
        return after;
    }

    private void requireConnection(Map<String, Object> row) {
        boolean complete = !isBlank(row.get("host"))
                && row.get("port") != null
                && !isBlank(row.get("database_name"))
                && !isBlank(row.get("username"));
        if (!complete) {
            throw new ApiException(HttpStatus.CONFLICT, "数据源连接信息不完整，不能启用");
        }
    }

    private void requireUnlocked(Map<String, Object> row, String action) {
        if (number(row.get("locked")) == 1) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "数据源已锁定，不能" + action + "；请先通过审批解锁（SYS-1003）");
        }
    }

    private void requireApprover(HttpServletRequest request) {
        Object raw = request == null ? null : request.getAttribute("lqedu.roles");
        List<?> roles = raw instanceof List<?> list ? list : List.of();
        boolean allowed = roles.stream().map(String::valueOf).anyMatch(role ->
                "ADMIN".equalsIgnoreCase(role)
                        || "PLATFORM_APPROVER".equalsIgnoreCase(role)
                        || "APPROVER".equalsIgnoreCase(role));
        if (!allowed) {
            throw new ApiException(HttpStatus.FORBIDDEN, "解锁数据源需要审批角色");
        }
    }

    private String actor(HttpServletRequest request) {
        Object actor = request == null ? null : request.getAttribute("lqedu.actor");
        return actor == null || String.valueOf(actor).isBlank() ? "console" : String.valueOf(actor);
    }

    private int number(Object value) {
        return value instanceof Number number ? number.intValue() : 0;
    }

    private boolean isBlank(Object value) {
        return value == null || String.valueOf(value).isBlank();
    }

    private DatasourceRequest normalize(DatasourceRequest request, String state) {
        if (request.name() == null || request.name().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "数据源名称不能为空");
        }
        String role = request.role() == null ? "" : request.role().toUpperCase();
        if (!ROLES.contains(role)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "数据源角色不合法");
        }
        String engine = request.engine() == null ? "" : request.engine().toUpperCase();
        if (!ENGINES.contains(engine)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "数据库引擎不合法");
        }
        if ("CLICKHOUSE".equals(engine) && !"LOG".equals(role)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ClickHouse 仅允许 LOG 角色");
        }
        String normalizedState = state.toUpperCase();
        if (!STATES.contains(normalizedState)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "数据源状态不合法");
        }
        int poolMin = request.poolMin() == null ? 2 : Math.max(0, request.poolMin());
        int poolMax = request.poolMax() == null ? 20 : Math.max(poolMin, request.poolMax());
        return new DatasourceRequest(request.name().strip(), role, engine,
                trim(request.host()), request.port(), trim(request.databaseName()),
                trim(request.username()), request.password(), trim(request.defaultSchema()),
                poolMin, poolMax, normalizedState);
    }

    private String trim(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private Integer asInteger(Object value) {
        return value == null ? null : ((Number) value).intValue();
    }

    private void verifyQuery(Connection connection) throws Exception {
        try (Statement statement = connection.createStatement()) {
            statement.setQueryTimeout(5);
            try (ResultSet resultSet = statement.executeQuery("SELECT 1")) {
                if (!resultSet.next()) {
                    throw new IllegalStateException("数据库未返回查询结果");
                }
            }
        }
    }

    private int defaultPort(String engine) {
        return switch (engine) {
            case "POSTGRESQL" -> 5432;
            case "KINGBASE" -> 54321;
            case "MYSQL" -> 3306;
            case "CLICKHOUSE" -> 8123;
            default -> 0;
        };
    }
}