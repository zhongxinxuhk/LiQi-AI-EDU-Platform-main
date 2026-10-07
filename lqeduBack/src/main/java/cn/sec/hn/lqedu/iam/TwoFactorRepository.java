package cn.sec.hn.lqedu.iam;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 两步验证持久层（{@code sys_user_two_factor} / {@code sys_user_two_factor_backup_code}，V26）。
 *
 * <p>并发口径：登录校验与启停流程都先 {@link #findForUpdate} 拿行锁再改状态，
 * 使「读计数 → 判锁定 → 写计数」在并发请求间串行化（见 {@link TwoFactorService} 的
 * {@code @Transactional} 用法）。{@link #recordFailure} 之类相对计数不在这里做，
 * 避免把业务判定下推到 SQL 里难以测试。
 */
@Repository
public class TwoFactorRepository {

    private final JdbcTemplate jdbcTemplate;

    public TwoFactorRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 单行快照；{@code status} 为 PENDING / ENABLED，{@code lockedUntil} 可空。 */
    public record TwoFactorRow(
            String secret,
            String status,
            int failedAttempts,
            OffsetDateTime lockedUntil,
            OffsetDateTime enabledAt
    ) {
    }

    /** 读取（不加锁），用于状态查询。 */
    public Optional<TwoFactorRow> find(UUID userId) {
        return queryRow("""
                SELECT secret, status, failed_attempts, locked_until, enabled_at
                  FROM sys_user_two_factor
                 WHERE user_id = ?
                """, userId);
    }

    /** 读取并加行锁；必须在事务内调用。 */
    public Optional<TwoFactorRow> findForUpdate(UUID userId) {
        return queryRow("""
                SELECT secret, status, failed_attempts, locked_until, enabled_at
                  FROM sys_user_two_factor
                 WHERE user_id = ?
                   FOR UPDATE
                """, userId);
    }

    private Optional<TwoFactorRow> queryRow(String sql, UUID userId) {
        return jdbcTemplate.query(sql, (resultSet, rowNumber) -> new TwoFactorRow(
                resultSet.getString("secret"),
                resultSet.getString("status"),
                resultSet.getInt("failed_attempts"),
                resultSet.getObject("locked_until", OffsetDateTime.class),
                resultSet.getObject("enabled_at", OffsetDateTime.class)
        ), userId).stream().findFirst();
    }

    /**
     * 登记（或重新登记）待确认密钥。
     *
     * <p>已存在行时整体覆盖并把状态拉回 PENDING、计数清零 —— 用户放弃上一次登记后
     * 重新获取属于正常路径，旧密钥立即作废。
     */
    public void upsertPending(UUID userId, String secret) {
        jdbcTemplate.update("""
                INSERT INTO sys_user_two_factor (user_id, secret, status, failed_attempts, locked_until, enabled_at)
                VALUES (?, ?, 'PENDING', 0, NULL, NULL)
                ON CONFLICT (user_id) DO UPDATE
                   SET secret = EXCLUDED.secret,
                       status = 'PENDING',
                       failed_attempts = 0,
                       locked_until = NULL,
                       last_failed_at = NULL,
                       enabled_at = NULL,
                       updated_at = NOW()
                """, userId, secret);
    }

    public void enable(UUID userId, OffsetDateTime enabledAt) {
        jdbcTemplate.update("""
                UPDATE sys_user_two_factor
                   SET status = 'ENABLED',
                       enabled_at = ?,
                       failed_attempts = 0,
                       locked_until = NULL,
                       last_failed_at = NULL,
                       updated_at = NOW()
                 WHERE user_id = ?
                """, enabledAt, userId);
    }

    public void clearFailures(UUID userId) {
        jdbcTemplate.update("""
                UPDATE sys_user_two_factor
                   SET failed_attempts = 0, locked_until = NULL, updated_at = NOW()
                 WHERE user_id = ?
                   AND (failed_attempts <> 0 OR locked_until IS NOT NULL)
                """, userId);
    }

    public void updateFailure(UUID userId, int failedAttempts, OffsetDateTime lockedUntil, OffsetDateTime lastFailedAt) {
        jdbcTemplate.update("""
                UPDATE sys_user_two_factor
                   SET failed_attempts = ?, locked_until = ?, last_failed_at = ?, updated_at = NOW()
                 WHERE user_id = ?
                """, failedAttempts, lockedUntil, lastFailedAt, userId);
    }

    /** 关闭两步验证：状态行与全部备用码一并删除（同一事务内由 Service 调用）。 */
    public void deleteAll(UUID userId) {
        deleteBackupCodes(userId);
        jdbcTemplate.update("DELETE FROM sys_user_two_factor WHERE user_id = ?", userId);
    }

    public void deleteBackupCodes(UUID userId) {
        jdbcTemplate.update("DELETE FROM sys_user_two_factor_backup_code WHERE user_id = ?", userId);
    }

    public int countUnusedBackupCodes(UUID userId) {
        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                  FROM sys_user_two_factor_backup_code
                 WHERE user_id = ? AND used_at IS NULL
                """, Integer.class, userId);
        return count == null ? 0 : count;
    }

    /** 未消费备用码的哈希列表；顺序按哈希字典序，固定顺序便于测试与排查。 */
    public List<String> findUnusedBackupCodeHashes(UUID userId) {
        return jdbcTemplate.queryForList("""
                SELECT code_hash
                  FROM sys_user_two_factor_backup_code
                 WHERE user_id = ? AND used_at IS NULL
                 ORDER BY code_hash
                """, String.class, userId);
    }

    /** 启用确认时整体替换备用码集合。 */
    public void replaceBackupCodes(UUID userId, List<String> codeHashes) {
        deleteBackupCodes(userId);
        for (String codeHash : codeHashes) {
            jdbcTemplate.update("""
                    INSERT INTO sys_user_two_factor_backup_code (user_id, code_hash)
                    VALUES (?, ?)
                    """, userId, codeHash);
        }
    }

    /** 消费一个备用码；返回受影响行数（0 = 并发下已被其他请求消费）。 */
    public int markBackupCodeUsed(UUID userId, String codeHash, OffsetDateTime usedAt) {
        return jdbcTemplate.update("""
                UPDATE sys_user_two_factor_backup_code
                   SET used_at = ?
                 WHERE user_id = ? AND code_hash = ? AND used_at IS NULL
                """, usedAt, userId, codeHash);
    }
}