package cn.sec.hn.lqedu.iam;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class IamGovernanceRepository {

    public record RoleCountRow(String role, long totalUsers, long activeUsers, long frozenUsers) {}

    public record SecurityPolicyRecord(
            int maxLoginAttempts,
            int lockoutMinutes,
            int minPasswordLength,
            boolean requireStrongPassword,
            int sessionTimeoutMinutes,
            Instant updatedAt
    ) {
        public static SecurityPolicyRecord defaults() {
            return new SecurityPolicyRecord(5, 15, 8, false, 120, Instant.now());
        }
    }

    public record LoginLockoutRecord(
            String username,
            int failedAttempts,
            Instant lockedUntil,
            Instant lastFailedAt
    ) {}

    private final JdbcTemplate jdbcTemplate;
    private final JdbcTemplate userJdbcTemplate;

    public IamGovernanceRepository(
            JdbcTemplate jdbcTemplate,
            @Qualifier("iamUserJdbcTemplate") JdbcTemplate userJdbcTemplate
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.userJdbcTemplate = userJdbcTemplate;
    }

    public Map<String, RoleCountRow> summarizeRoleCounts() {
        List<RoleCountRow> rows = userJdbcTemplate.query("""
                SELECT r.role,
                       COUNT(DISTINCT u.id) AS total_users,
                       COUNT(DISTINCT CASE WHEN u.status = 'ACTIVE' THEN u.id END) AS active_users,
                       COUNT(DISTINCT CASE WHEN u.status <> 'ACTIVE' THEN u.id END) AS frozen_users
                  FROM app_user_role r
                  JOIN app_user u ON u.id = r.user_id
                 GROUP BY r.role
                """, (rs, rowNum) -> new RoleCountRow(
                rs.getString("role"),
                rs.getLong("total_users"),
                rs.getLong("active_users"),
                rs.getLong("frozen_users")
        ));
        Map<String, RoleCountRow> map = new HashMap<>();
        for (RoleCountRow row : rows) {
            map.put(row.role(), row);
        }
        return map;
    }

    public SecurityPolicyRecord getSecurityPolicy() {
        try {
            SecurityPolicyRecord record = jdbcTemplate.queryForObject("""
                    SELECT max_login_attempts, lockout_minutes, min_password_length,
                           require_strong_password, session_timeout_minutes, updated_at
                      FROM iam_security_policy
                     WHERE id = 'default'
                    """, this::mapPolicy);
            return record == null ? SecurityPolicyRecord.defaults() : record;
        } catch (DataAccessException ignored) {
            return SecurityPolicyRecord.defaults();
        }
    }

    public SecurityPolicyRecord upsertSecurityPolicy(
            int maxLoginAttempts,
            int lockoutMinutes,
            int minPasswordLength,
            boolean requireStrongPassword,
            int sessionTimeoutMinutes
    ) {
        Instant now = Instant.now();
        int updated = jdbcTemplate.update("""
                UPDATE iam_security_policy
                   SET max_login_attempts = ?,
                       lockout_minutes = ?,
                       min_password_length = ?,
                       require_strong_password = ?,
                       session_timeout_minutes = ?,
                       updated_at = ?
                 WHERE id = 'default'
                """, maxLoginAttempts, lockoutMinutes, minPasswordLength, requireStrongPassword, sessionTimeoutMinutes, Timestamp.from(now));
        if (updated == 0) {
            jdbcTemplate.update("""
                    INSERT INTO iam_security_policy (
                        id, max_login_attempts, lockout_minutes, min_password_length,
                        require_strong_password, session_timeout_minutes, updated_at
                    ) VALUES ('default', ?, ?, ?, ?, ?, ?)
                    """, maxLoginAttempts, lockoutMinutes, minPasswordLength, requireStrongPassword, sessionTimeoutMinutes, Timestamp.from(now));
        }
        return new SecurityPolicyRecord(
                maxLoginAttempts,
                lockoutMinutes,
                minPasswordLength,
                requireStrongPassword,
                sessionTimeoutMinutes,
                now
        );
    }

    public Optional<LoginLockoutRecord> findLockout(String username) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT username, failed_attempts, locked_until, last_failed_at
                      FROM iam_login_lockout
                     WHERE username = ?
                    """, this::mapLockout, username.toLowerCase()));
        } catch (DataAccessException ignored) {
            return Optional.empty();
        }
    }

    public LoginLockoutRecord recordFailure(String username, int maxAttempts, int lockoutMinutes) {
        String normalized = username.toLowerCase();
        Instant now = Instant.now();
        Optional<LoginLockoutRecord> existing = findLockout(normalized);
        int nextAttempts = existing.map(r -> r.failedAttempts() + 1).orElse(1);
        Instant lockedUntil = nextAttempts >= maxAttempts ? now.plusSeconds(lockoutMinutes * 60L) : null;
        Timestamp lockedTs = lockedUntil == null ? null : Timestamp.from(lockedUntil);

        if (existing.isPresent()) {
            jdbcTemplate.update("""
                    UPDATE iam_login_lockout
                       SET failed_attempts = ?,
                           locked_until = ?,
                           last_failed_at = ?
                     WHERE username = ?
                    """, nextAttempts, lockedTs, Timestamp.from(now), normalized);
        } else {
            jdbcTemplate.update("""
                    INSERT INTO iam_login_lockout (username, failed_attempts, locked_until, last_failed_at)
                    VALUES (?, ?, ?, ?)
                    """, normalized, nextAttempts, lockedTs, Timestamp.from(now));
        }
        return new LoginLockoutRecord(normalized, nextAttempts, lockedUntil, now);
    }

    public void clearLockout(String username) {
        try {
            jdbcTemplate.update("DELETE FROM iam_login_lockout WHERE username = ?", username.toLowerCase());
        } catch (DataAccessException ignored) {
            // graceful fallback when lockout table is unavailable in lightweight tests
        }
    }

    public List<LoginLockoutRecord> listLockouts() {
        try {
            return jdbcTemplate.query("""
                    SELECT username, failed_attempts, locked_until, last_failed_at
                      FROM iam_login_lockout
                     ORDER BY last_failed_at DESC
                    """, this::mapLockout);
        } catch (DataAccessException ignored) {
            return List.of();
        }
    }

    private SecurityPolicyRecord mapPolicy(ResultSet rs, int rowNum) throws SQLException {
        Timestamp ts = rs.getTimestamp("updated_at");
        return new SecurityPolicyRecord(
                rs.getInt("max_login_attempts"),
                rs.getInt("lockout_minutes"),
                rs.getInt("min_password_length"),
                rs.getBoolean("require_strong_password"),
                rs.getInt("session_timeout_minutes"),
                ts == null ? Instant.now() : ts.toInstant()
        );
    }

    private LoginLockoutRecord mapLockout(ResultSet rs, int rowNum) throws SQLException {
        Timestamp lockedUntil = rs.getTimestamp("locked_until");
        Timestamp lastFailed = rs.getTimestamp("last_failed_at");
        return new LoginLockoutRecord(
                rs.getString("username"),
                rs.getInt("failed_attempts"),
                lockedUntil == null ? null : lockedUntil.toInstant(),
                lastFailed == null ? Instant.now() : lastFailed.toInstant()
        );
    }
}
