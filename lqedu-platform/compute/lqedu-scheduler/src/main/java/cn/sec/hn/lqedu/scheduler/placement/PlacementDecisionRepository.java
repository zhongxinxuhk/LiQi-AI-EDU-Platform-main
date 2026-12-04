package cn.sec.hn.lqedu.scheduler.placement;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * sched.placement_decision 持久化 [TD-6.1]。
 */
@Repository
public class PlacementDecisionRepository {

    private final JdbcTemplate jdbc;
    private final RowMapper<PlacementDecision> mapper = this::mapDecision;

    public PlacementDecisionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(PlacementDecision decision) {
        jdbc.update("""
                INSERT INTO sched.placement_decision(
                    id, job_id, node_id, pool_id, score, candidate_count,
                    score_detail, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, decision.id(), decision.jobId(), decision.nodeId(), decision.poolId(),
                decision.score(), decision.candidateCount(), decision.scoreDetail(),
                Timestamp.from(decision.createdAt()));
    }

    public Optional<PlacementDecision> findLatestByJob(UUID jobId) {
        return jdbc.query("""
                SELECT id, job_id, node_id, pool_id, score, candidate_count,
                       score_detail, created_at
                  FROM sched.placement_decision
                 WHERE job_id = ?
                 ORDER BY created_at DESC, id DESC
                 LIMIT 1
                """, mapper, jobId).stream().findFirst();
    }

    public List<PlacementDecision> findByJob(UUID jobId) {
        return jdbc.query("""
                SELECT id, job_id, node_id, pool_id, score, candidate_count,
                       score_detail, created_at
                  FROM sched.placement_decision
                 WHERE job_id = ?
                 ORDER BY created_at DESC, id DESC
                """, mapper, jobId);
    }

    private PlacementDecision mapDecision(ResultSet rs, int rowNum) throws SQLException {
        Timestamp createdAt = rs.getTimestamp("created_at");
        return new PlacementDecision(
                rs.getObject("id", UUID.class),
                rs.getObject("job_id", UUID.class),
                rs.getString("node_id"),
                rs.getString("pool_id"),
                rs.getDouble("score"),
                rs.getInt("candidate_count"),
                rs.getString("score_detail"),
                createdAt == null ? null : createdAt.toInstant());
    }
}
