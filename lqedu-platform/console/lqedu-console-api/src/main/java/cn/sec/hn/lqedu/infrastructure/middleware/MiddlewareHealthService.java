package cn.sec.hn.lqedu.infrastructure.middleware;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.util.List;
import java.util.Map;

/**
 * 中间件健康检查：按 sys_infra 中的登记项做 TCP 可达性探测，不读取任何环境变量。
 */
@Service
public class MiddlewareHealthService {

    private final JdbcTemplate jdbc;

    public MiddlewareHealthService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public MiddlewareHealthResponse checkAll() {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, name, kind, endpoint FROM sys_infra
                WHERE enabled = 1 ORDER BY name
                """);
        return MiddlewareHealthResponse.of(rows.stream().map(this::check).toList());
    }

    private MiddlewareComponentHealth check(Map<String, Object> row) {
        long start = System.nanoTime();
        String name = String.valueOf(row.get("name"));
        try {
            String detail = probe(String.valueOf(row.get("endpoint")), String.valueOf(row.get("kind")));
            mark(row, "UP", detail);
            return MiddlewareComponentHealth.up(name, elapsedMillis(start), detail);
        } catch (Exception exception) {
            String note = exception.getMessage() == null
                    ? exception.getClass().getSimpleName() : exception.getMessage();
            mark(row, "DOWN", note);
            return MiddlewareComponentHealth.down(name, elapsedMillis(start), exception);
        }
    }

    private void mark(Map<String, Object> row, String state, String note) {
        jdbc.update("""
                UPDATE sys_infra SET state = ?, last_checked_at = datetime('now'),
                       last_note = ?, updated_at = datetime('now'), version = version + 1
                WHERE id = ?
                """, state, note, row.get("id"));
    }

    public static String probe(String endpoint, String kind) throws Exception {
        String host;
        int port;
        if (endpoint.contains("://")) {
            URI uri = URI.create(endpoint);
            host = uri.getHost();
            port = uri.getPort() > 0 ? uri.getPort() : defaultPort(kind);
        } else {
            String[] parts = endpoint.split(":", 2);
            host = parts[0];
            port = parts.length > 1 ? Integer.parseInt(parts[1]) : defaultPort(kind);
        }
        if (host == null || host.isBlank() || port <= 0) {
            throw new IllegalArgumentException("无法解析中间件地址：" + endpoint);
        }
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 3000);
        }
        return "TCP " + host + ":" + port + " 可达";
    }

    private static int defaultPort(String kind) {
        return switch (kind) {
            case "REDIS" -> 6379;
            case "RABBITMQ" -> 5672;
            case "S3" -> 443;
            default -> 80;
        };
    }

    private long elapsedMillis(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }
}