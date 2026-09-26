package cn.sec.hn.lqedu.grading;

import cn.sec.hn.lqedu.assignment.SubmissionRecord;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class GradingRepository {
    private final JdbcTemplate jdbcTemplate;

    public GradingRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 提交及其所属作业信息（用于归属与满分校验）。 */
    public record SubmissionContext(SubmissionRecord submission, BigDecimal totalScore, UUID courseId) {
    }

    public Optional<SubmissionContext> findSubmissionContext(UUID submissionId) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT sub.id, sub.assignment_id, sub.student_id, sub.content, sub.file_url,
                           sub.status, sub.submitted_at, sub.graded_by, sub.score, sub.feedback, sub.graded_at,
                           COALESCE(u.display_name_zh, u.display_name_en, u.username) AS student_name,
                           a.total_score,
                           a.course_id
                      FROM edu_submission sub
                      JOIN app_user u ON u.id = sub.student_id
                      JOIN edu_assignment a ON a.id = sub.assignment_id
                     WHERE sub.id = ?
                    """, (rs, rowNum) -> new SubmissionContext(
                    new SubmissionRecord(
                            rs.getObject("id", UUID.class),
                            rs.getObject("assignment_id", UUID.class),
                            rs.getObject("student_id", UUID.class),
                            rs.getString("student_name"),
                            rs.getString("content"),
                            rs.getString("file_url"),
                            rs.getString("status"),
                            rs.getObject("submitted_at", java.time.OffsetDateTime.class),
                            rs.getObject("graded_by", UUID.class),
                            rs.getBigDecimal("score"),
                            rs.getString("feedback"),
                            rs.getObject("graded_at", java.time.OffsetDateTime.class)
                    ),
                    rs.getBigDecimal("total_score"),
                    rs.getObject("course_id", UUID.class)
            ), submissionId));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public List<SubmissionRecord> listUngradedSubmissions(UUID assignmentId) {
        return jdbcTemplate.query("""
                SELECT sub.id, sub.assignment_id, sub.student_id, sub.content, sub.file_url,
                       sub.status, sub.submitted_at, sub.graded_by, sub.score, sub.feedback, sub.graded_at,
                       COALESCE(u.display_name_zh, u.display_name_en, u.username) AS student_name
                  FROM edu_submission sub
                  JOIN app_user u ON u.id = sub.student_id
                 WHERE sub.assignment_id = ?
                   AND sub.score IS NULL
                 ORDER BY sub.submitted_at ASC
                """, (rs, rowNum) -> new SubmissionRecord(
                rs.getObject("id", UUID.class),
                rs.getObject("assignment_id", UUID.class),
                rs.getObject("student_id", UUID.class),
                rs.getString("student_name"),
                rs.getString("content"),
                rs.getString("file_url"),
                rs.getString("status"),
                rs.getObject("submitted_at", java.time.OffsetDateTime.class),
                rs.getObject("graded_by", UUID.class),
                rs.getBigDecimal("score"),
                rs.getString("feedback"),
                rs.getObject("graded_at", java.time.OffsetDateTime.class)
        ), assignmentId);
    }

    /** 更新提交分数并写入评分记录；记录冲突（同模式重复评分）覆盖为最新值。 */
    public GradingRecord recordGrading(UUID submissionId, String mode, BigDecimal score, String detail) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO edu_grading_record (id, submission_id, mode, score, detail, status, finished_at)
                VALUES (?, ?, ?, ?, ?, 'SUCCEEDED', NOW())
                ON CONFLICT (submission_id, mode) DO UPDATE
                   SET score = EXCLUDED.score,
                       detail = EXCLUDED.detail,
                       status = 'SUCCEEDED',
                       finished_at = NOW()
                RETURNING id, submission_id, mode, score, detail, status, created_at, finished_at
                """, (rs, rowNum) -> new GradingRecord(
                rs.getObject("id", UUID.class),
                rs.getObject("submission_id", UUID.class),
                rs.getString("mode"),
                rs.getBigDecimal("score"),
                rs.getString("detail"),
                rs.getString("status"),
                rs.getObject("created_at", java.time.OffsetDateTime.class),
                rs.getObject("finished_at", java.time.OffsetDateTime.class)
        ), UUID.randomUUID(), submissionId, mode, score, detail);
    }

    public void updateSubmissionGrade(UUID submissionId, BigDecimal score, String feedback, UUID gradedBy) {
        jdbcTemplate.update("""
                UPDATE edu_submission
                   SET score = ?,
                       feedback = ?,
                       graded_by = ?,
                       status = 'GRADED',
                       graded_at = NOW()
                 WHERE id = ?
                """, score, feedback, gradedBy, submissionId);
    }
}