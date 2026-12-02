package cn.sec.hn.lqedu.console.task;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.security.SecretCodec;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 底座任务：当前提供真实的服务连通性探测，任务状态与进度落 sys_task。
 */
@Service
public class TaskService {

    private final JdbcTemplate jdbc;
    private final SecretCodec secrets;
    private final ExecutorService executor = Executors.newFixedThreadPool(4);
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    public TaskService(JdbcTemplate jdbc, SecretCodec secrets) {
        this.jdbc = jdbc;
        this.secrets = secrets;
    }

    public List<Map<String, Object>> list(int limit) {
        int size = Math.max(1, Math.min(limit, 100));
        return jdbc.queryForList("""
                SELECT id, title, type, state, progress_current, progress_total,
                       message, created_at, started_at, finished_at
                FROM sys_task
                ORDER BY created_at DESC
                LIMIT ?
                """, size);
    }

    public Map<String, Object> get(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, title, type, state, progress_current, progress_total,
                       message, payload_json, error_detail,
                       created_at, started_at, finished_at
                FROM sys_task WHERE id = ?
                """, id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "任务不存在");
        }
        return rows.get(0);
    }

    public Map<String, Object> createServiceProbe(String serviceId) {
        List<Map<String, Object>> services = jdbc.queryForList(
                "SELECT * FROM sys_service WHERE id = ?", serviceId);
        if (services.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "服务不存在");
        }
        return enqueueServiceProbe(services.get(0));
    }

    public Map<String, Object> createServiceProbeByCode(String code) {
        List<Map<String, Object>> services = jdbc.queryForList(
                "SELECT * FROM sys_service WHERE code = ?", code);
        if (services.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "服务不存在");
        }
        Object endpoint = services.get(0).get("endpoint");
        if (endpoint == null || String.valueOf(endpoint).isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "服务尚未配置主机地址");
        }
        return enqueueServiceProbe(services.get(0));
    }

    private Map<String, Object> enqueueServiceProbe(Map<String, Object> service) {
        String taskId = UUID.randomUUID().toString();
        String title = "服务连通性探测 · " + service.get("name");
        jdbc.update("""
                INSERT INTO sys_task(id, queue_code, type, title, state, payload_json,
                                     progress_current, progress_total, scheduled_at,
                                     created_by, created_at, updated_at)
                VALUES (?, 'probe', 'SERVICE_PROBE', ?, 'QUEUED', ?, 0, 100,
                        datetime('now'), 'console', datetime('now'), datetime('now'))
                """, taskId, title, "{\"serviceId\":\"" + service.get("id") + "\"}");
        executor.submit(() -> runProbe(taskId, service));
        return get(taskId);
    }

    public Map<String, Object> createDatasourceProbe(String datasourceId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM sys_datasource WHERE id = ?", datasourceId);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "数据源不存在");
        }
        Map<String, Object> datasource = rows.get(0);
        if (datasource.get("host") == null || datasource.get("port") == null
                || datasource.get("database_name") == null || datasource.get("username") == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "数据源缺少主机、端口、库名或用户名");
        }
        String taskId = UUID.randomUUID().toString();
        String title = "数据源连通性探测 · " + datasource.get("name");
        jdbc.update("""
                INSERT INTO sys_task(id, queue_code, type, title, state, payload_json,
                                     progress_current, progress_total, scheduled_at,
                                     created_by, created_at, updated_at)
                VALUES (?, 'probe', 'DATASOURCE_PROBE', ?, 'QUEUED', ?, 0, 100,
                        datetime('now'), 'console', datetime('now'), datetime('now'))
                """, taskId, title, "{\"datasourceId\":\"" + datasourceId + "\"}");
        executor.submit(() -> runDatasourceProbe(taskId, datasource));
        return get(taskId);
    }

    private void runDatasourceProbe(String taskId, Map<String, Object> datasource) {
        jdbc.update("""
                UPDATE sys_task SET state = 'RUNNING', started_at = datetime('now'),
                       updated_at = datetime('now') WHERE id = ?
                """, taskId);
        try {
            String note = probeDatasource(datasource);
            markDatasource(datasource, true, note);
            finish(taskId, "SUCCEEDED", note);
        } catch (Exception e) {
            String note = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            if (note.length() > 400) {
                note = note.substring(0, 400);
            }
            markDatasource(datasource, false, note);
            jdbc.update("""
                    UPDATE sys_task SET state = 'FAILED', progress_current = 100,
                           message = ?, error_detail = ?, finished_at = datetime('now'),
                           updated_at = datetime('now') WHERE id = ?
                    """, "探测失败：" + note, note, taskId);
        }
    }

    private void markDatasource(Map<String, Object> datasource, boolean ok, String note) {
        jdbc.update("""
                UPDATE sys_datasource SET last_tested_at = datetime('now'), last_test_ok = ?,
                       last_test_note = ?, updated_at = datetime('now'), version = version + 1
                WHERE id = ?
                """, ok ? 1 : 0, note, datasource.get("id"));
    }

    private String probeDatasource(Map<String, Object> datasource) throws Exception {
        String host = String.valueOf(datasource.get("host"));
        int port = ((Number) datasource.get("port")).intValue();
        String database = String.valueOf(datasource.get("database_name"));
        String engine = String.valueOf(datasource.get("engine"));
        String target = host + ":" + port + "/" + database;
        String url = switch (engine) {
            case "POSTGRESQL" -> "jdbc:postgresql://" + target;
            case "KINGBASE" -> "jdbc:kingbase8://" + target;
            case "MYSQL" -> "jdbc:mysql://" + target + "?connectTimeout=5000&socketTimeout=5000";
            case "CLICKHOUSE" -> "jdbc:clickhouse://" + target + "?connect_timeout=5000";
            default -> throw new IllegalArgumentException("不支持的数据库引擎：" + engine);
        };
        String cipher = (String) datasource.get("password_cipher");
        Properties properties = new Properties();
        properties.setProperty("user", String.valueOf(datasource.get("username")));
        properties.setProperty("password", cipher == null ? "" : secrets.decrypt(cipher));

        DriverManager.setLoginTimeout(5);
        long start = System.nanoTime();
        try (Connection connection = DriverManager.getConnection(url, properties)) {
            DatabaseMetaData meta = connection.getMetaData();
            verifyQuery(connection);
            long latency = (System.nanoTime() - start) / 1_000_000;
            return meta.getDatabaseProductName() + " " + meta.getDatabaseProductVersion()
                    + " · " + latency + "ms · 查询正常";
        }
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

    private void runProbe(String taskId, Map<String, Object> service) {
        jdbc.update("""
                UPDATE sys_task SET state = 'RUNNING', started_at = datetime('now'),
                       updated_at = datetime('now') WHERE id = ?
                """, taskId);
        try {
            String note = probe(service);
            markService(service, "UP", note);
            finish(taskId, "SUCCEEDED", note);
        } catch (Exception e) {
            String note = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            markService(service, "DOWN", note);
            jdbc.update("""
                    UPDATE sys_task SET state = 'FAILED', progress_current = 100,
                           message = ?, error_detail = ?, finished_at = datetime('now'),
                           updated_at = datetime('now') WHERE id = ?
                    """, "探测失败：" + note, note, taskId);
        }
    }

    private void markService(Map<String, Object> service, String state, String note) {
        jdbc.update("""
                UPDATE sys_service SET state = ?, last_checked_at = datetime('now'),
                       last_note = ?, updated_at = datetime('now'), version = version + 1
                WHERE id = ?
                """, state, note, service.get("id"));
    }

    private void finish(String taskId, String state, String note) {
        jdbc.update("""
                UPDATE sys_task SET state = ?, progress_current = 100, message = ?,
                       finished_at = datetime('now'), updated_at = datetime('now')
                WHERE id = ?
                """, state, note, taskId);
    }

    private String probe(Map<String, Object> service) throws Exception {
        String endpoint = String.valueOf(service.get("endpoint"));
        String protocol = String.valueOf(service.get("protocol"));
        URI uri = URI.create(endpoint);
        if (protocol.startsWith("WS")) {
            int port = uri.getPort() > 0 ? uri.getPort() : (protocol.endsWith("S") ? 443 : 80);
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(uri.getHost(), port), 3000);
            }
            return "TCP " + uri.getHost() + ":" + port + " 可达";
        }
        String base = endpoint.endsWith("/") ? endpoint.substring(0, endpoint.length() - 1) : endpoint;
        String path = String.valueOf(service.getOrDefault("health_path", "/api/v1/ping"));
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(base + path))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() >= 400) {
            throw new IllegalStateException("HTTP " + response.statusCode());
        }
        String body = response.body() == null ? "" : response.body().strip();
        if (body.length() > 120) {
            body = body.substring(0, 120) + "…";
        }
        return "HTTP " + response.statusCode() + (body.isEmpty() ? "" : " · " + body);
    }
}