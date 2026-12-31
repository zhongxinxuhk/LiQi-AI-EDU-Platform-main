package cn.sec.hn.lqedu.audit;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Repository
public class AuditLogRepository {
    private final JdbcTemplate jdbcTemplate;

    public AuditLogRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void insert(
            AuditEventType eventType,
            UUID actorUserId,
            String actorRole,
            String actorUsername,
            String action,
            String target,
            String method,
            String path,
            Integer statusCode,
            boolean success,
            String ipAddress,
            String userAgent,
            String detail
    ) {
        jdbcTemplate.update("""
                INSERT INTO audit_log (
                    id, event_type, actor_user_id, actor_role, actor_username, action, target,
                    method, path, status_code, success, ip_address, user_agent, detail
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), eventType.name(), actorUserId, actorRole, actorUsername, action, target,
                method, path, statusCode, success, ipAddress, userAgent, detail);
    }

    public List<AuditLogRecord> list(AuditEventType eventType, UUID actorUserId, String query, int limit, int offset) {
        return list(eventType, actorUserId, null, query, limit, offset);
    }

    public List<AuditLogRecord> list(AuditEventType eventType, UUID actorUserId, UUID organizationId, String query, int limit, int offset) {
        ArrayList<Object> args = new ArrayList<>();
        String where = buildWhere(eventType, actorUserId, organizationId, query, args);
        args.add(limit);
        args.add(offset);
        return jdbcTemplate.query("""
                SELECT l.id, l.event_type, l.actor_user_id, l.actor_role, l.actor_username,
                       COALESCE(NULLIF(u.display_name_zh, ''), NULLIF(u.display_name_en, ''), u.username, l.actor_username) AS actor_display_name,
                       l.action, l.target, l.method, l.path, l.status_code, l.success,
                       l.ip_address, l.user_agent, l.detail, l.created_at
                  FROM audit_log l
             LEFT JOIN app_user u ON u.id = l.actor_user_id
                """ + where + """
              ORDER BY l.created_at DESC
                 LIMIT ? OFFSET ?
                """, this::mapRecord, args.toArray());
    }

    public long count(AuditEventType eventType, UUID actorUserId, String query) {
        return count(eventType, actorUserId, null, query);
    }

    public long count(AuditEventType eventType, UUID actorUserId, UUID organizationId, String query) {
        ArrayList<Object> args = new ArrayList<>();
        String where = buildWhere(eventType, actorUserId, organizationId, query, args);
        Long total = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                  FROM audit_log l
             LEFT JOIN app_user u ON u.id = l.actor_user_id
                """ + where, Long.class, args.toArray());
        return total == null ? 0 : total;
    }

    private String buildWhere(AuditEventType eventType, UUID actorUserId, UUID organizationId, String query, ArrayList<Object> args) {
        ArrayList<String> clauses = new ArrayList<>();
        if (eventType != null) {
            clauses.add("l.event_type = ?");
            args.add(eventType.name());
        }
        if (actorUserId != null) {
            clauses.add("l.actor_user_id = ?");
            args.add(actorUserId);
        }
        if (organizationId != null) {
            clauses.add("l.organization_id = ?");
            args.add(organizationId);
        }
        if (query != null && !query.isBlank()) {
            clauses.add("""
                    (
                        l.action ILIKE ?
                     OR l.target ILIKE ?
                     OR l.path ILIKE ?
                     OR l.actor_username ILIKE ?
                     OR u.username ILIKE ?
                     OR u.display_name_zh ILIKE ?
                     OR u.display_name_en ILIKE ?
                    )
                    """);
            String pattern = "%" + query.trim() + "%";
            for (int i = 0; i < 7; i++) {
                args.add(pattern);
            }
        }
        return clauses.isEmpty() ? "" : " WHERE " + String.join(" AND ", clauses) + " ";
    }

    private AuditLogRecord mapRecord(ResultSet rs, int rowNum) throws SQLException {
        return new AuditLogRecord(
                rs.getObject("id", UUID.class),
                AuditEventType.valueOf(rs.getString("event_type")),
                rs.getObject("actor_user_id", UUID.class),
                rs.getString("actor_role"),
                rs.getString("actor_username"),
                rs.getString("actor_display_name"),
                rs.getString("action"),
                rs.getString("target"),
                rs.getString("method"),
                rs.getString("path"),
                (Integer) rs.getObject("status_code"),
                rs.getBoolean("success"),
                rs.getString("ip_address"),
                rs.getString("user_agent"),
                rs.getString("detail"),
                rs.getObject("created_at", java.time.OffsetDateTime.class)
        );
    }
}
