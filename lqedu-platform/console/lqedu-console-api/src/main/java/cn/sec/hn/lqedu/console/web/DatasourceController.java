package cn.sec.hn.lqedu.console.web;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.security.SecretCodec;
import cn.sec.hn.lqedu.console.task.TaskService;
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

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/datasources")
public class DatasourceController {

    public record DatasourceRequest(String name, String role, String engine, String host,
                                    Integer port, String databaseName, String username,
                                    String password, String defaultSchema, Integer poolMin,
                                    Integer poolMax, String state) {
    }

    private static final List<String> ROLES = List.of("BUSINESS", "LOG", "SCHED", "OBSERVABILITY");
    private static final List<String> ENGINES = List.of("POSTGRESQL", "KINGBASE", "MYSQL", "CLICKHOUSE");
    private static final List<String> STATES = List.of("DRAFT", "ACTIVE", "DISABLED", "MAINTENANCE");

    private final JdbcTemplate jdbc;
    private final SecretCodec secrets;
    private final TaskService tasks;

    public DatasourceController(JdbcTemplate jdbc, SecretCodec secrets, TaskService tasks) {
        this.jdbc = jdbc;
        this.secrets = secrets;
        this.tasks = tasks;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return jdbc.queryForList("""
                SELECT id, name, role, engine, state, locked, host, port, database_name,
                       username, (password_cipher IS NOT NULL) AS has_password,
                       default_schema, pool_min, pool_max, last_tested_at, last_test_ok,
                       last_test_note, created_at, updated_at
                FROM sys_datasource ORDER BY name
                """);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@RequestBody DatasourceRequest request) {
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
        return get(id);
    }

    @PutMapping("/{id}")
    public Map<String, Object> update(@PathVariable String id, @RequestBody DatasourceRequest request) {
        Map<String, Object> existing = get(id);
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
        return get(id);
    }

    @PostMapping("/{id}/test")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> test(@PathVariable String id) {
        return tasks.createDatasourceProbe(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        try {
            int rows = jdbc.update("DELETE FROM sys_datasource WHERE id = ?", id);
            if (rows == 0) {
                throw new ApiException(HttpStatus.NOT_FOUND, "数据源不存在");
            }
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(HttpStatus.CONFLICT, "数据源仍被服务绑定，先解除绑定再删除");
        }
    }

    private Map<String, Object> get(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, name, role, engine, state, locked, host, port, database_name,
                       username, password_cipher, default_schema, pool_min, pool_max,
                       last_tested_at, last_test_ok, created_at, updated_at
                FROM sys_datasource WHERE id = ?
                """, id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "数据源不存在");
        }
        Map<String, Object> row = rows.get(0);
        row.put("has_password", row.remove("password_cipher") != null);
        return row;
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
}