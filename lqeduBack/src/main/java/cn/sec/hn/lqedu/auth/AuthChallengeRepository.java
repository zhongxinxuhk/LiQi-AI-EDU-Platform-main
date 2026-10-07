package cn.sec.hn.lqedu.auth;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 登录挑战持久层（{@code sys_auth_challenge}，P1-12）。
 *
 * <p>P1-12 之前挑战存在 Next BFF 的进程内 Map：多实例互相不可见、重启即失效、
 * 过期项只增不删。现在唯一状态在 PG：创建即入库，消费即删 ——
 * {@code DELETE ... RETURNING} 单语句原子，并发提交同一 challengeId 时只有一方拿得到行，
 * 重放由数据库而不是应用代码挡住（应用层「先查再删」在两次操作之间有竞态窗口）。
 */
@Repository
public class AuthChallengeRepository {

    private final JdbcTemplate jdbcTemplate;

    public AuthChallengeRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 清理已过期挑战（创建路径调用；过期行量级小，检索走 expires_at 索引）。 */
    public int purgeExpired() {
        return jdbcTemplate.update("DELETE FROM sys_auth_challenge WHERE expires_at <= NOW()");
    }

    public void insert(String challengeId, String nonce, String role, OffsetDateTime expiresAt) {
        jdbcTemplate.update("""
                INSERT INTO sys_auth_challenge (challenge_id, nonce, role, expires_at)
                VALUES (?, ?, ?, ?)
                """, challengeId, nonce, role, expiresAt);
    }

    /**
     * 原子消费：删除并返回尚未过期的挑战；不存在或已过期都返回空。
     *
     * <p>过期判定用数据库时钟（{@code NOW()}）而不是应用时钟：多实例部署时各节点时钟
     * 允许有偏差，过期这类安全判定必须单一时钟源。
     */
    public Optional<ChallengeRow> consume(String challengeId) {
        List<ChallengeRow> rows = jdbcTemplate.query("""
                DELETE FROM sys_auth_challenge
                 WHERE challenge_id = ?
                   AND expires_at > NOW()
                RETURNING nonce, role
                """, (rs, rowNum) -> new ChallengeRow(rs.getString("nonce"), rs.getString("role")), challengeId);
        return rows.stream().findFirst();
    }

    public record ChallengeRow(String nonce, String role) {
    }
}