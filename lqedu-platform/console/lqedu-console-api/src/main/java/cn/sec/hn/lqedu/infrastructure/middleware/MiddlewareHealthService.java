package cn.sec.hn.lqedu.infrastructure.middleware;

import cn.sec.hn.lqedu.console.security.SecretCodec;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 基础设施健康检查：Redis/RabbitMQ/S3 使用登记凭据做协议级探测，OpenStack/PVE 暂做 TCP 可达性探测。
 */
@Service
public class MiddlewareHealthService {

    private final JdbcTemplate jdbc;
    private final SecretCodec secrets;

    public MiddlewareHealthService(JdbcTemplate jdbc, SecretCodec secrets) {
        this.jdbc = jdbc;
        this.secrets = secrets;
    }

    public MiddlewareHealthResponse checkAll() {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, name, kind, endpoint, username, secret_cipher, params_json FROM sys_infra
                WHERE enabled = 1 ORDER BY name
                """);
        return MiddlewareHealthResponse.of(rows.stream().map(this::check).toList());
    }

    private MiddlewareComponentHealth check(Map<String, Object> row) {
        long start = System.nanoTime();
        String name = String.valueOf(row.get("name"));
        try {
            String detail = probe(row);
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

    public String probe(Map<String, Object> row) throws Exception {
        String cipher = (String) row.get("secret_cipher");
        String secret = cipher == null ? null : secrets.decrypt(cipher);
        return ProtocolProbe.probe(
                String.valueOf(row.get("kind")),
                String.valueOf(row.get("endpoint")),
                (String) row.get("username"),
                secret,
                (String) row.get("params_json"));
    }

    private long elapsedMillis(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }
}