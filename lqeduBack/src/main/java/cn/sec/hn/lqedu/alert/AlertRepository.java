package cn.sec.hn.lqedu.alert;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class AlertRepository {
    private final JdbcTemplate jdbcTemplate;

    public AlertRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<AlertRecord> list(AlertSeverity severity, AlertStatus status, String query, int limit, int offset) {
        ArrayList<Object> args = new ArrayList<>();
        String where = buildWhere(severity, status, query, args);
        args.add(limit);
        args.add(offset);
        return jdbcTemplate.query("""
                SELECT a.id, a.severity, a.title, a.source, a.status, a.handled_by,
                       COALESCE(NULLIF(u.display_name_zh, ''), NULLIF(u.display_name_en, ''), u.username) AS handled_by_name,
                       a.handle_note, a.handled_at, a.created_at
                  FROM sys_alert a
             LEFT JOIN app_user u ON u.id = a.handled_by
                """ + where + """
              ORDER BY a.created_at DESC
                 LIMIT ? OFFSET ?
                """, this::mapRecord, args.toArray());
    }

    public long count(AlertSeverity severity, AlertStatus status, String query) {
        ArrayList<Object> args = new ArrayList<>();
        String where = buildWhere(severity, status, query, args);
        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_alert a " + where, Long.class, args.toArray());
        return total == null ? 0 : total;
    }

    /** 汇总计数：按级别 3 项 + 按状态 3 项，一条 SQL 取全书（页面统计卡的数据源）。 */
    public AlertSummaryRecord summary() {
        return jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FILTER (WHERE severity = 'CRITICAL')     AS critical,
                       COUNT(*) FILTER (WHERE severity = 'WARNING')      AS warning,
                       COUNT(*) FILTER (WHERE severity = 'INFO')         AS info,
                       COUNT(*) FILTER (WHERE status = 'ACTIVE')         AS active,
                       COUNT(*) FILTER (WHERE status = 'ACKNOWLEDGED')   AS acknowledged,
                       COUNT(*) FILTER (WHERE status = 'RESOLVED')       AS resolved
                  FROM sys_alert
                """, (rs, rowNum) -> new AlertSummaryRecord(
                rs.getLong("critical"),
                rs.getLong("warning"),
                rs.getLong("info"),
                rs.getLong("active"),
                rs.getLong("acknowledged"),
                rs.getLong("resolved")));
    }

    public Optional<AlertRecord> findById(UUID id) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT a.id, a.severity, a.title, a.source, a.status, a.handled_by,
                           COALESCE(NULLIF(u.display_name_zh, ''), NULLIF(u.display_name_en, ''), u.username) AS handled_by_name,
                           a.handle_note, a.handled_at, a.created_at
                      FROM sys_alert a
                 LEFT JOIN app_user u ON u.id = a.handled_by
                     WHERE a.id = ?
                    """, this::mapRecord, id));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    /**
     * 确认告警：仅当仍为 ACTIVE 时写入处理人 / 处理时间。
     *
     * <p>WHERE 带 {@code status = 'ACTIVE'} 是为了并发安全 —— 两个管理员同时点「确认」
     * 时只有一方能改状态，另一方拿到的是更新后的记录（幂等，不覆盖首个处理人）。
     */
    public Optional<AlertRecord> acknowledge(UUID id, UUID actorId) {
        jdbcTemplate.update("""
                UPDATE sys_alert
                   SET status = 'ACKNOWLEDGED',
                       handled_by = ?,
                       handled_at = NOW()
                 WHERE id = ?
                   AND status = 'ACTIVE'
                """, actorId, id);
        return findById(id);
    }

    private String buildWhere(AlertSeverity severity, AlertStatus status, String query, ArrayList<Object> args) {
        ArrayList<String> clauses = new ArrayList<>();
        if (severity != null) {
            clauses.add("a.severity = ?");
            args.add(severity.name());
        }
        if (status != null) {
            clauses.add("a.status = ?");
            args.add(status.name());
        }
        if (query != null && !query.isBlank()) {
            clauses.add("(a.title ILIKE ? OR a.source ILIKE ?)");
            String pattern = "%" + query.trim() + "%";
            args.add(pattern);
            args.add(pattern);
        }
        return clauses.isEmpty() ? "" : " WHERE " + String.join(" AND ", clauses) + " ";
    }

    private AlertRecord mapRecord(ResultSet rs, int rowNum) throws SQLException {
        return new AlertRecord(
                rs.getObject("id", UUID.class),
                AlertSeverity.valueOf(rs.getString("severity")),
                rs.getString("title"),
                rs.getString("source"),
                AlertStatus.valueOf(rs.getString("status")),
                rs.getObject("handled_by", UUID.class),
                rs.getString("handled_by_name"),
                rs.getString("handle_note"),
                rs.getObject("handled_at", java.time.OffsetDateTime.class),
                rs.getObject("created_at", java.time.OffsetDateTime.class));
    }
}
