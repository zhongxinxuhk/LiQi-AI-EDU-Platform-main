package cn.sec.hn.lqedu.console.task;

import cn.sec.hn.lqedu.console.security.SecretCodec;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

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

/**
 * 任务引擎的内置探测执行器。
 *
 * <p>只负责执行并返回结果，状态迁移、租约和事件由 {@link TaskService} 统一处理。
 */
@Component
class TaskProbeRunner {

    record Outcome(boolean ok, boolean paused, String message, String error) {
        static Outcome success(String message) {
            return new Outcome(true, false, message, null);
        }

        static Outcome paused(String message) {
            return new Outcome(false, true, message, null);
        }

        static Outcome failure(String message, String error) {
            return new Outcome(false, false, message, error);
        }
    }

    private final JdbcTemplate jdbc;
    private final SecretCodec secrets;
    private final DatasourceMigrationService migrations;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    TaskProbeRunner(JdbcTemplate jdbc, SecretCodec secrets, DatasourceMigrationService migrations) {
        this.jdbc = jdbc;
        this.secrets = secrets;
        this.migrations = migrations;
    }

    Outcome run(Map<String, Object> task) throws Exception {
        String type = String.valueOf(task.get("type"));
        return switch (type) {
            case "SERVICE_PROBE" -> runServiceProbe(payloadId(task, "serviceId"));
            case "DATASOURCE_PROBE" -> runDatasourceProbe(payloadId(task, "datasourceId"));
            case "MIGRATE_DATASOURCE" -> migrations.runMigration(task);
            default -> throw new IllegalArgumentException("不支持的任务类型：" + type);
        };
    }

    private String payloadId(Map<String, Object> task, String field) throws Exception {
        String raw = (String) task.get("payload_json");
        if (!StringUtils.hasText(raw)) {
            throw new IllegalArgumentException("任务缺少请求载荷");
        }
        JsonNode payload = json.readTree(raw);
        String id = payload.path(field).asText(null);
        if (!StringUtils.hasText(id)) {
            throw new IllegalArgumentException("任务载荷缺少 " + field);
        }
        return id;
    }

    private Outcome runServiceProbe(String serviceId) throws Exception {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM sys_service WHERE id = ?", serviceId);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("服务不存在：" + serviceId);
        }
        Map<String, Object> service = rows.get(0);
        try {
            String note = probe(service);
            markService(service, "UP", note);
            return Outcome.success(note);
        } catch (Exception exception) {
            String note = note(exception);
            markService(service, "DOWN", note);
            return Outcome.failure("探测失败：" + note, note);
        }
    }

    private Outcome runDatasourceProbe(String datasourceId) throws Exception {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM sys_datasource WHERE id = ?", datasourceId);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("数据源不存在：" + datasourceId);
        }
        Map<String, Object> datasource = rows.get(0);
        try {
            String note = probeDatasource(datasource);
            markDatasource(datasource, true, note);
            return Outcome.success(note);
        } catch (Exception exception) {
            String note = note(exception);
            markDatasource(datasource, false, note);
            return Outcome.failure("探测失败：" + note, note);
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

    private void markService(Map<String, Object> service, String state, String note) {
        jdbc.update("""
                UPDATE sys_service SET state = ?, last_checked_at = datetime('now'),
                       last_note = ?, updated_at = datetime('now'), version = version + 1
                WHERE id = ?
                """, state, note, service.get("id"));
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

    private String note(Exception exception) {
        String note = exception.getMessage() == null
                ? exception.getClass().getSimpleName() : exception.getMessage();
        return note.length() > 400 ? note.substring(0, 400) : note;
    }
}
