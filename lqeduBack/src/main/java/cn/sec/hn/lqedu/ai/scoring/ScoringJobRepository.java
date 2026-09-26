package cn.sec.hn.lqedu.ai.scoring;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class ScoringJobRepository {
    private final JdbcTemplate jdbcTemplate;

    public ScoringJobRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<ScoringJobRecord> findById(UUID id) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT id, submission_id, status, result_score, result_detail,
                           started_at, finished_at, created_at
                      FROM ai_grade_job
                     WHERE id = ?
                    """, this::map, id));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public List<ScoringJobRecord> listBySubmission(UUID submissionId) {
        return jdbcTemplate.query("""
                SELECT id, submission_id, status, result_score, result_detail,
                       started_at, finished_at, created_at
                  FROM ai_grade_job
                 WHERE submission_id = ?
                 ORDER BY created_at DESC
                """, this::map, submissionId);
    }

    public ScoringJobRecord create(UUID id, UUID submissionId, String status) {
        jdbcTemplate.update("""
                INSERT INTO ai_grade_job (id, submission_id, status, started_at)
                VALUES (?, ?, ?, NOW())
                """, id, submissionId, status);
        return findById(id).orElseThrow();
    }

    public ScoringJobRecord updateStatus(UUID id, String status) {
        jdbcTemplate.update("""
                UPDATE ai_grade_job
                   SET status = ?
                 WHERE id = ?
                """, status, id);
        return findById(id).orElseThrow();
    }

    public ScoringJobRecord finish(UUID id, String status, BigDecimal score, String detail) {
        jdbcTemplate.update("""
                UPDATE ai_grade_job
                   SET status = ?,
                       result_score = ?,
                       result_detail = ?,
                       finished_at = NOW()
                 WHERE id = ?
                """, status, score, detail, id);
        return findById(id).orElseThrow();
    }

    private ScoringJobRecord map(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        return new ScoringJobRecord(
                rs.getObject("id", UUID.class),
                rs.getObject("submission_id", UUID.class),
                rs.getString("status"),
                rs.getBigDecimal("result_score"),
                rs.getString("result_detail"),
                rs.getObject("started_at", java.time.OffsetDateTime.class),
                rs.getObject("finished_at", java.time.OffsetDateTime.class),
                rs.getObject("created_at", java.time.OffsetDateTime.class)
        );
    }
}