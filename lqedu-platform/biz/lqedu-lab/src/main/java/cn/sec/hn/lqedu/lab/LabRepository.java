package cn.sec.hn.lqedu.lab;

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
 * lab schema 持久化仓库：实验模板、评测用例、学生提交与成绩 [TD-7.1]。
 */
@Repository
public class LabRepository {

    public record LabTemplate(
            UUID id,
            String code,
            String title,
            String courseCode,
            String version,
            String description,
            String imageId,
            int cpuCores,
            int memoryMb,
            int gpuCount,
            int ttlMinutes,
            String starterCode,
            boolean enabled,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record LabTestCase(
            UUID id,
            UUID templateId,
            String name,
            String expectedKeyword,
            int weight,
            int sortOrder,
            Instant createdAt) {
    }

    public record LabSubmission(
            UUID id,
            UUID templateId,
            UUID userId,
            UUID classId,
            UUID jobId,
            String jobStatus,
            String workspaceUrl,
            String codeContent,
            String reportSummary,
            String status,
            Integer score,
            int maxScore,
            String evaluator,
            String feedback,
            Instant submittedAt,
            Instant evaluatedAt,
            Instant createdAt,
            Instant updatedAt) {
    }

    private final JdbcTemplate jdbc;
    private final RowMapper<LabTemplate> templateMapper = this::mapTemplate;
    private final RowMapper<LabTestCase> caseMapper = this::mapCase;
    private final RowMapper<LabSubmission> submissionMapper = this::mapSubmission;

    public LabRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ==================== 模板 ====================

    public List<LabTemplate> listTemplates(Boolean enabledOnly) {
        if (Boolean.TRUE.equals(enabledOnly)) {
            return jdbc.query("SELECT * FROM lab.lab_template WHERE enabled = TRUE ORDER BY created_at DESC", templateMapper);
        }
        return jdbc.query("SELECT * FROM lab.lab_template ORDER BY created_at DESC", templateMapper);
    }

    public Optional<LabTemplate> findTemplate(UUID id) {
        return jdbc.query("SELECT * FROM lab.lab_template WHERE id = ?", templateMapper, id).stream().findFirst();
    }

    public Optional<LabTemplate> findTemplateByCode(String code) {
        return jdbc.query("SELECT * FROM lab.lab_template WHERE code = ?", templateMapper, code).stream().findFirst();
    }

    public void insertTemplate(LabTemplate t) {
        jdbc.update("""
                INSERT INTO lab.lab_template(
                    id, code, title, course_code, version, description, image_id,
                    cpu_cores, memory_mb, gpu_count, ttl_minutes, starter_code, enabled,
                    created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, t.id(), t.code(), t.title(), t.courseCode(), t.version(), t.description(),
                t.imageId(), t.cpuCores(), t.memoryMb(), t.gpuCount(), t.ttlMinutes(),
                t.starterCode(), t.enabled(), ts(t.createdAt()), ts(t.updatedAt()));
    }

    public int updateTemplate(LabTemplate t) {
        return jdbc.update("""
                UPDATE lab.lab_template
                   SET title = ?, course_code = ?, version = ?, description = ?, image_id = ?,
                       cpu_cores = ?, memory_mb = ?, gpu_count = ?, ttl_minutes = ?,
                       starter_code = ?, enabled = ?, updated_at = ?
                 WHERE id = ?
                """, t.title(), t.courseCode(), t.version(), t.description(), t.imageId(),
                t.cpuCores(), t.memoryMb(), t.gpuCount(), t.ttlMinutes(), t.starterCode(),
                t.enabled(), ts(t.updatedAt()), t.id());
    }

    public int deleteTemplate(UUID id) {
        return jdbc.update("DELETE FROM lab.lab_template WHERE id = ?", id);
    }

    // ==================== 评测用例 ====================

    public List<LabTestCase> listCases(UUID templateId) {
        return jdbc.query(
                "SELECT * FROM lab.lab_test_case WHERE template_id = ? ORDER BY sort_order ASC, created_at ASC",
                caseMapper, templateId);
    }

    public void insertCase(LabTestCase c) {
        jdbc.update("""
                INSERT INTO lab.lab_test_case(id, template_id, name, expected_keyword, weight, sort_order, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, c.id(), c.templateId(), c.name(), c.expectedKeyword(), c.weight(), c.sortOrder(), ts(c.createdAt()));
    }

    public int deleteCase(UUID templateId, UUID caseId) {
        return jdbc.update("DELETE FROM lab.lab_test_case WHERE id = ? AND template_id = ?", caseId, templateId);
    }

    // ==================== 提交与成绩 ====================

    public void insertSubmission(LabSubmission s) {
        jdbc.update("""
                INSERT INTO lab.lab_submission(
                    id, template_id, user_id, class_id, job_id, job_status, workspace_url,
                    code_content, report_summary, status, score, max_score, evaluator, feedback,
                    submitted_at, evaluated_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, s.id(), s.templateId(), s.userId(), s.classId(), s.jobId(), s.jobStatus(),
                s.workspaceUrl(), s.codeContent(), s.reportSummary(), s.status(), s.score(),
                s.maxScore(), s.evaluator(), s.feedback(), ts(s.submittedAt()), ts(s.evaluatedAt()),
                ts(s.createdAt()), ts(s.updatedAt()));
    }

    public Optional<LabSubmission> findSubmission(UUID id) {
        return jdbc.query("SELECT * FROM lab.lab_submission WHERE id = ?", submissionMapper, id).stream().findFirst();
    }

    public List<LabSubmission> listSubmissions(UUID userId, UUID templateId, int limit) {
        if (userId != null && templateId != null) {
            return jdbc.query("""
                    SELECT * FROM lab.lab_submission
                     WHERE user_id = ? AND template_id = ?
                     ORDER BY created_at DESC LIMIT ?
                    """, submissionMapper, userId, templateId, limit);
        }
        if (userId != null) {
            return jdbc.query("""
                    SELECT * FROM lab.lab_submission
                     WHERE user_id = ?
                     ORDER BY created_at DESC LIMIT ?
                    """, submissionMapper, userId, limit);
        }
        if (templateId != null) {
            return jdbc.query("""
                    SELECT * FROM lab.lab_submission
                     WHERE template_id = ?
                     ORDER BY created_at DESC LIMIT ?
                    """, submissionMapper, templateId, limit);
        }
        return jdbc.query("SELECT * FROM lab.lab_submission ORDER BY created_at DESC LIMIT ?", submissionMapper, limit);
    }

    public void updateSubmissionJobState(UUID id, String jobStatus, String workspaceUrl, Instant now) {
        jdbc.update("""
                UPDATE lab.lab_submission
                   SET job_status = ?, workspace_url = COALESCE(?, workspace_url), updated_at = ?
                 WHERE id = ?
                """, jobStatus, workspaceUrl, ts(now), id);
    }

    public void updateSubmissionContent(UUID id, String codeContent, String reportSummary, Instant now) {
        jdbc.update("""
                UPDATE lab.lab_submission
                   SET code_content = ?, report_summary = ?, status = 'SUBMITTED',
                       submitted_at = ?, updated_at = ?
                 WHERE id = ?
                """, codeContent, reportSummary, ts(now), ts(now), id);
    }

    public void updateSubmissionGrade(UUID id, int score, int maxScore, String evaluator,
                                      String feedback, Instant now) {
        jdbc.update("""
                UPDATE lab.lab_submission
                   SET status = 'GRADED', score = ?, max_score = ?, evaluator = ?,
                       feedback = ?, evaluated_at = ?, updated_at = ?
                 WHERE id = ?
                """, score, maxScore, evaluator, feedback, ts(now), ts(now), id);
    }

    private LabTemplate mapTemplate(ResultSet rs, int rowNum) throws SQLException {
        return new LabTemplate(
                rs.getObject("id", UUID.class),
                rs.getString("code"),
                rs.getString("title"),
                rs.getString("course_code"),
                rs.getString("version"),
                rs.getString("description"),
                rs.getString("image_id"),
                rs.getInt("cpu_cores"),
                rs.getInt("memory_mb"),
                rs.getInt("gpu_count"),
                rs.getInt("ttl_minutes"),
                rs.getString("starter_code"),
                rs.getBoolean("enabled"),
                instant(rs, "created_at"),
                instant(rs, "updated_at"));
    }

    private LabTestCase mapCase(ResultSet rs, int rowNum) throws SQLException {
        return new LabTestCase(
                rs.getObject("id", UUID.class),
                rs.getObject("template_id", UUID.class),
                rs.getString("name"),
                rs.getString("expected_keyword"),
                rs.getInt("weight"),
                rs.getInt("sort_order"),
                instant(rs, "created_at"));
    }

    private LabSubmission mapSubmission(ResultSet rs, int rowNum) throws SQLException {
        Object rawScore = rs.getObject("score");
        Integer score = rawScore == null ? null : ((Number) rawScore).intValue();
        return new LabSubmission(
                rs.getObject("id", UUID.class),
                rs.getObject("template_id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getObject("class_id", UUID.class),
                rs.getObject("job_id", UUID.class),
                rs.getString("job_status"),
                rs.getString("workspace_url"),
                rs.getString("code_content"),
                rs.getString("report_summary"),
                rs.getString("status"),
                score,
                rs.getInt("max_score"),
                rs.getString("evaluator"),
                rs.getString("feedback"),
                instant(rs, "submitted_at"),
                instant(rs, "evaluated_at"),
                instant(rs, "created_at"),
                instant(rs, "updated_at"));
    }

    private static Instant instant(ResultSet rs, String col) throws SQLException {
        Timestamp t = rs.getTimestamp(col);
        return t == null ? null : t.toInstant();
    }

    private static Timestamp ts(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }
}
