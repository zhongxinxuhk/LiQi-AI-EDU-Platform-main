package cn.sec.hn.lqedu.auth;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import org.springframework.jdbc.core.ResultSetExtractor;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 单设备登录占用持久层（{@code sys_auth_active_login}，P1-12）。
 *
 * <p>同一 role + username 一行；并发登录用事务级咨询锁串行化（见
 * {@link #lockByKey(String, String)}）；过期行视为不存在，由写入路径机会式清理。
 */
@Repository
public class ActiveLoginRepository {

    private final JdbcTemplate jdbcTemplate;

    public ActiveLoginRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 清理已过期占用行。 */
    public int purgeExpired() {
        return jdbcTemplate.update("DELETE FROM sys_auth_active_login WHERE expires_at <= NOW()");
    }

    /**
     * 以 role+username 为粒度取事务级咨询锁，把「同一账号的并发登录」串行化。
     *
     * <p>为什么需要它：先查后写在并发下会双写；只靠唯一键兜底则第二笔会以重复键异常
     * 收场（500 而不是确定的「冲突 / 放行」结论）。咨询锁随事务提交自动释放，
     * 不需要显式解锁，也不会产生孤儿锁。不同账号各用各的锁，互不阻塞。
     */
    public void lockByKey(String role, String username) {
        // pg_advisory_xact_lock 返回 void，不能走 queryForObject(Long.class)；
        // 用 ResultSetExtractor 执行并丢弃结果（锁的持有本身就是目的）。
        jdbcTemplate.query(
                "SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                (ResultSetExtractor<Void>) rs -> null,
                role + ":" + username);
    }

    /** 锁内读取当前占用行（{@code FOR UPDATE}：本事务持有行锁直到提交）。 */
    public Optional<ActiveLoginRow> findForUpdate(String role, String username) {
        List<ActiveLoginRow> rows = jdbcTemplate.query("""
                SELECT device_id, device_label, last_seen_at, expires_at
                  FROM sys_auth_active_login
                 WHERE role = ? AND username = ?
                   FOR UPDATE
                """, (rs, rowNum) -> new ActiveLoginRow(
                        rs.getString("device_id"),
                        rs.getString("device_label"),
                        rs.getObject("last_seen_at", OffsetDateTime.class),
                        rs.getObject("expires_at", OffsetDateTime.class)), role, username);
        return rows.stream().findFirst();
    }

    public void insert(String role, String username, String deviceId, String deviceLabel,
                       OffsetDateTime lastSeenAt, OffsetDateTime expiresAt) {
        jdbcTemplate.update("""
                INSERT INTO sys_auth_active_login
                    (role, username, device_id, device_label, last_seen_at, expires_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, role, username, deviceId, deviceLabel, lastSeenAt, expiresAt);
    }

    public void update(String role, String username, String deviceId, String deviceLabel,
                       OffsetDateTime lastSeenAt, OffsetDateTime expiresAt) {
        jdbcTemplate.update("""
                UPDATE sys_auth_active_login
                   SET device_id = ?, device_label = ?, last_seen_at = ?, expires_at = ?, updated_at = NOW()
                 WHERE role = ? AND username = ?
                """, deviceId, deviceLabel, lastSeenAt, expiresAt, role, username);
    }

    public record ActiveLoginRow(String deviceId, String deviceLabel,
                                 OffsetDateTime lastSeenAt, OffsetDateTime expiresAt) {
    }
}