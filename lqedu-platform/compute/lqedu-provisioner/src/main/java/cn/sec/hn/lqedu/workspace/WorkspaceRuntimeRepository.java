package cn.sec.hn.lqedu.workspace;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class WorkspaceRuntimeRepository {
    private final JdbcTemplate jdbcTemplate;

    public WorkspaceRuntimeRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void saveRunning(UUID sessionId, String provider, String instanceId,
                            String endpointHost, int endpointPort, String basePath,
                            OffsetDateTime expiresAt) {
        jdbcTemplate.update("""
                INSERT INTO provisioner.workspace_runtime (
                    session_id, provider, instance_id, endpoint_host, endpoint_port,
                    base_path, status, expires_at
                ) VALUES (?, ?, ?, ?, ?, ?, 'RUNNING', ?)
                ON CONFLICT (session_id) DO UPDATE
                   SET provider = EXCLUDED.provider,
                       instance_id = EXCLUDED.instance_id,
                       endpoint_host = EXCLUDED.endpoint_host,
                       endpoint_port = EXCLUDED.endpoint_port,
                       base_path = EXCLUDED.base_path,
                       status = 'RUNNING',
                       last_error = NULL,
                       expires_at = EXCLUDED.expires_at,
                       updated_at = NOW()
                """, sessionId, provider, instanceId, endpointHost, endpointPort, basePath, expiresAt);
    }

    public void saveFailed(UUID sessionId, String provider, String basePath,
                           OffsetDateTime expiresAt, String error) {
        jdbcTemplate.update("""
                INSERT INTO provisioner.workspace_runtime (
                    session_id, provider, base_path, status, last_error, expires_at
                ) VALUES (?, ?, ?, 'FAILED', ?, ?)
                ON CONFLICT (session_id) DO UPDATE
                   SET provider = EXCLUDED.provider,
                       base_path = EXCLUDED.base_path,
                       status = 'FAILED',
                       last_error = EXCLUDED.last_error,
                       expires_at = EXCLUDED.expires_at,
                       updated_at = NOW()
                """, sessionId, provider, basePath, error, expiresAt);
    }

    public Optional<WorkspaceRuntime> find(UUID sessionId) {
        return jdbcTemplate.query("""
                SELECT session_id, provider, instance_id, endpoint_host, endpoint_port,
                       base_path, status, last_error, expires_at
                  FROM provisioner.workspace_runtime
                 WHERE session_id = ?
                """, this::map, sessionId).stream().findFirst();
    }

    public List<WorkspaceRuntime> findExpired(int limit) {
        return jdbcTemplate.query("""
                SELECT session_id, provider, instance_id, endpoint_host, endpoint_port,
                       base_path, status, last_error, expires_at
                  FROM provisioner.workspace_runtime
                 WHERE status <> 'STOPPED'
                   AND expires_at <= NOW()
                 ORDER BY expires_at
                 LIMIT ?
                """, this::map, limit);
    }

    public void markStopped(UUID sessionId) {
        jdbcTemplate.update("""
                UPDATE provisioner.workspace_runtime
                   SET status = 'STOPPED',
                       last_error = NULL,
                       updated_at = NOW()
                 WHERE session_id = ?
                """, sessionId);
    }

    public void markFailed(UUID sessionId, String error) {
        jdbcTemplate.update("""
                UPDATE provisioner.workspace_runtime
                   SET status = 'FAILED',
                       last_error = ?,
                       updated_at = NOW()
                 WHERE session_id = ?
                """, error, sessionId);
    }

    private WorkspaceRuntime map(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        return new WorkspaceRuntime(
                rs.getObject("session_id", UUID.class),
                rs.getString("provider"),
                rs.getString("instance_id"),
                rs.getString("endpoint_host"),
                rs.getInt("endpoint_port"),
                rs.getString("base_path"),
                rs.getString("status"),
                rs.getString("last_error"),
                rs.getObject("expires_at", OffsetDateTime.class)
        );
    }
}
