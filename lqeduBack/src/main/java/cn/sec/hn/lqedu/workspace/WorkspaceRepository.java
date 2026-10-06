package cn.sec.hn.lqedu.workspace;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

@Repository
public class WorkspaceRepository {
    private final JdbcTemplate jdbcTemplate;

    public WorkspaceRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public WorkspaceSessionRecord upsertSession(UUID userId, String labId, OffsetDateTime expiresAt) {
        UUID sessionId = UUID.randomUUID();
        String proxyBasePath = "/api/workspaces/" + sessionId + "/proxy";
        return jdbcTemplate.queryForObject("""
                INSERT INTO lab_workspace_session (
                    id, user_id, lab_id, status, proxy_base_path, expires_at
                ) VALUES (?, ?, ?, 'STARTING', ?, ?)
                ON CONFLICT (user_id, lab_id) DO UPDATE
                   SET status = CASE
                           WHEN lab_workspace_session.expires_at <= NOW() THEN 'STARTING'
                           WHEN lab_workspace_session.status = 'STOPPED' THEN 'STARTING'
                           ELSE lab_workspace_session.status
                       END,
                       proxy_base_path = CASE
                           WHEN lab_workspace_session.expires_at <= NOW() THEN EXCLUDED.proxy_base_path
                           WHEN lab_workspace_session.status = 'STOPPED' THEN EXCLUDED.proxy_base_path
                           ELSE lab_workspace_session.proxy_base_path
                       END,
                       expires_at = EXCLUDED.expires_at,
                       last_seen_at = NOW(),
                       updated_at = NOW()
                RETURNING id, user_id, lab_id, status, proxy_base_path, expires_at
                """, this::mapSession, sessionId, userId, labId, proxyBasePath, expiresAt);
    }

    public WorkspaceSessionRecord markRunning(UUID sessionId) {
        return jdbcTemplate.queryForObject("""
                UPDATE lab_workspace_session
                   SET status = 'RUNNING',
                       last_seen_at = NOW(),
                       updated_at = NOW()
                 WHERE id = ?
                RETURNING id, user_id, lab_id, status, proxy_base_path, expires_at
                """, this::mapSession, sessionId);
    }

    public Optional<WorkspaceSessionRecord> findActiveSession(UUID sessionId) {
        return jdbcTemplate.query("""
                SELECT id, user_id, lab_id, status, proxy_base_path, expires_at
                  FROM lab_workspace_session
                 WHERE id = ?
                   AND status <> 'STOPPED'
                   AND expires_at > NOW()
                """, this::mapSession, sessionId).stream().findFirst();
    }

    /** 按 id 取任意状态的会话（含已停止 / 已过期），供停止与归属校验使用。 */
    public Optional<WorkspaceSessionRecord> findById(UUID sessionId) {
        return jdbcTemplate.query("""
                SELECT id, user_id, lab_id, status, proxy_base_path, expires_at
                  FROM lab_workspace_session
                 WHERE id = ?
                """, this::mapSession, sessionId).stream().findFirst();
    }

    public WorkspaceSessionRecord markStopped(UUID sessionId) {
        return jdbcTemplate.queryForObject("""
                UPDATE lab_workspace_session
                   SET status = 'STOPPED',
                       last_seen_at = NOW(),
                       updated_at = NOW()
                 WHERE id = ?
                RETURNING id, user_id, lab_id, status, proxy_base_path, expires_at
                """, this::mapSession, sessionId);
    }

    private WorkspaceSessionRecord mapSession(ResultSet rs, int rowNum) throws SQLException {
        return new WorkspaceSessionRecord(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getString("lab_id"),
                rs.getString("status"),
                rs.getString("proxy_base_path"),
                rs.getObject("expires_at", OffsetDateTime.class)
        );
    }
}
