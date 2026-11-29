package cn.sec.hn.lqedu.assignment;

import cn.sec.hn.lqedu.iam.ApiException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class AssignmentRepository {
    private final JdbcTemplate jdbcTemplate;

    public AssignmentRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<AssignmentRecord> listAssignments(
            UUID courseId, String status, int limit, int offset) {
        ArrayList<Object> args = new ArrayList<>();
        List<String> clauses = scopedClauses("a.", null, courseId, status, args);
        args.add(limit);
        args.add(offset);
        String where = clauses.isEmpty() ? "" : " WHERE " + String.join(" AND ", clauses);
        return jdbcTemplate.query("""
                SELECT a.id, a.course_id, a.chapter_id, a.template_id, a.title, a.type,
                       a.description, a.total_score, a.deadline, a.status, a.created_by,
                       a.created_at, a.updated_at,
                       COUNT(s.id) AS submission_count
                  FROM edu_assignment a
                  LEFT JOIN edu_submission s ON s.assignment_id = a.id
                """ + where + """
                 GROUP BY a.id
                 ORDER BY a.created_at DESC
                 LIMIT ? OFFSET ?
                """, this::mapAssignment, args.toArray());
    }

    public long countAssignments(UUID courseId, String status) {
        ArrayList<Object> args = new ArrayList<>();
        List<String> clauses = scopedClauses("", null, courseId, status, args);
        String where = clauses.isEmpty() ? "" : " WHERE " + String.join(" AND ", clauses);
        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM edu_assignment" + where, Long.class, args.toArray());
        return total == null ? 0 : total;
    }

    /**
     * 教师维度作业列表：强制按「该教师的有效课程」收窄范围。
     *
     * <p>此处是越权修复点：未传 {@code courseId} 时不得退化为全平台作业查询。
     */
    public List<AssignmentRecord> listAssignmentsForTeacher(
            UUID teacherId, UUID courseId, String status, int limit, int offset) {
        requireTeacherScope(teacherId);
        ArrayList<Object> args = new ArrayList<>();
        List<String> clauses = scopedClauses("a.", teacherId, courseId, status, args);
        args.add(limit);
        args.add(offset);
        String where = " WHERE " + String.join(" AND ", clauses);
        return jdbcTemplate.query("""
                SELECT a.id, a.course_id, a.chapter_id, a.template_id, a.title, a.type,
                       a.description, a.total_score, a.deadline, a.status, a.created_by,
                       a.created_at, a.updated_at,
                       COUNT(s.id) AS submission_count
                  FROM edu_assignment a
                  LEFT JOIN edu_submission s ON s.assignment_id = a.id
                """ + where + """
                 GROUP BY a.id
                 ORDER BY a.created_at DESC
                 LIMIT ? OFFSET ?
                """, this::mapAssignment, args.toArray());
    }

    /** 教师维度作业总数：与 {@link #listAssignmentsForTeacher} 口径严格一致。 */
    public long countAssignmentsForTeacher(UUID teacherId, UUID courseId, String status) {
        requireTeacherScope(teacherId);
        ArrayList<Object> args = new ArrayList<>();
        List<String> clauses = scopedClauses("", teacherId, courseId, status, args);
        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM edu_assignment WHERE " + String.join(" AND ", clauses),
                Long.class, args.toArray());
        return total == null ? 0 : total;
    }

    private static void requireTeacherScope(UUID teacherId) {
        if (teacherId == null) {
            throw new IllegalArgumentException("teacherId must not be null for teacher-scoped queries");
        }
    }

    /**
     * 统计某教师名下「已提交但未批改」的提交数。
     *
     * <p>供教师教学工作台聚合接口取「待批改」指标使用。收窄范围的方式与
     * {@link #listAssignmentsForTeacher} 完全一致（按教师的有效课程子查询），
     * 避免跨教师统计。
     */
    public long countUngradedForTeacher(UUID teacherId) {
        requireTeacherScope(teacherId);
        Long total = jdbcTemplate.queryForObject("""
                SELECT COUNT(s.id)
                  FROM edu_submission s
                  JOIN edu_assignment a ON a.id = s.assignment_id
                 WHERE s.graded_at IS NULL
                   AND a.course_id IN (
                       SELECT ct.course_id FROM edu_course_teacher ct
                        WHERE ct.teacher_id = ? AND ct.status = 'ACTIVE')
                """, Long.class, teacherId);
        return total == null ? 0 : total;
    }

    /**
     * 构造 WHERE 片段。{@code teacherId} 非空时追加「课程归属该教师」的子查询，
     * 确保教师维度查询不会泄露他人课程数据。
     *
     * @param prefix 列名前缀，列表查询用 {@code "a."}，计数查询传空串
     */
    private static List<String> scopedClauses(
            String prefix, UUID teacherId, UUID courseId, String status, List<Object> args) {
        List<String> clauses = new ArrayList<>();
        if (teacherId != null) {
            clauses.add(prefix + "course_id IN ("
                    + "SELECT ct.course_id FROM edu_course_teacher ct "
                    + "WHERE ct.teacher_id = ? AND ct.status = 'ACTIVE')");
            args.add(teacherId);
        }
        if (courseId != null) {
            clauses.add(prefix + "course_id = ?");
            args.add(courseId);
        }
        if (status != null && !status.isBlank()) {
            clauses.add(prefix + "status = ?");
            args.add(status.trim());
        }
        return clauses;
    }

    public Optional<AssignmentRecord> findAssignmentById(UUID id) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT a.id, a.course_id, a.chapter_id, a.template_id, a.title, a.type,
                           a.description, a.total_score, a.deadline, a.status, a.created_by,
                           a.created_at, a.updated_at,
                           COUNT(s.id) AS submission_count
                      FROM edu_assignment a
                      LEFT JOIN edu_submission s ON s.assignment_id = a.id
                     WHERE a.id = ?
                     GROUP BY a.id
                    """, this::mapAssignment, id));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public AssignmentRecord createAssignment(AssignmentUpsertRequest request, UUID createdBy) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO edu_assignment (
                    id, course_id, chapter_id, template_id, title, type, description,
                    total_score, deadline, created_by
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, request.courseId(), request.chapterId(), request.templateId(),
                request.title().trim(), normalizeType(request.type()), blankToNull(request.description()),
                normalizeScore(request.totalScore()), request.deadline(), createdBy);
        return findAssignmentById(id).orElseThrow();
    }

    public Optional<AssignmentRecord> updateAssignmentStatus(UUID id, String status) {
        int updated = jdbcTemplate.update("""
                UPDATE edu_assignment
                   SET status = ?,
                       updated_at = NOW()
                 WHERE id = ?
                """, status, id);
        return updated > 0 ? findAssignmentById(id) : Optional.empty();
    }

    /* ── 提交 ── */

    public Optional<SubmissionRecord> findSubmission(UUID assignmentId, UUID studentId) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT sub.id, sub.assignment_id, sub.student_id, sub.content, sub.file_url,
                           sub.status, sub.submitted_at, sub.graded_by, sub.score, sub.feedback, sub.graded_at,
                           COALESCE(u.display_name_zh, u.display_name_en, u.username) AS student_name
                      FROM edu_submission sub
                      JOIN app_user u ON u.id = sub.student_id
                     WHERE sub.assignment_id = ?
                       AND sub.student_id = ?
                    """, this::mapSubmission, assignmentId, studentId));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    /** 新建或更新提交；已评分的提交不允许覆盖。 */
    public SubmissionRecord upsertSubmission(
            UUID assignmentId, UUID studentId, SubmissionUpsertRequest request, String status) {
        int written = jdbcTemplate.update("""
                INSERT INTO edu_submission (id, assignment_id, student_id, content, file_url, status, submitted_at)
                VALUES (?, ?, ?, ?, ?, ?, NOW())
                ON CONFLICT (assignment_id, student_id) DO UPDATE
                   SET content = EXCLUDED.content,
                       file_url = EXCLUDED.file_url,
                       status = EXCLUDED.status,
                       submitted_at = NOW()
                 WHERE edu_submission.score IS NULL
                """, UUID.randomUUID(), assignmentId, studentId, blankToNull(request.content()),
                blankToNull(request.fileUrl()), status);
        if (written == 0) {
            throw new ApiException(HttpStatus.CONFLICT, "作业已批改，不能重新提交。");
        }
        return findSubmission(assignmentId, studentId).orElseThrow();
    }

    public List<SubmissionRecord> listSubmissions(UUID assignmentId, int limit, int offset) {
        return jdbcTemplate.query("""
                SELECT sub.id, sub.assignment_id, sub.student_id, sub.content, sub.file_url,
                       sub.status, sub.submitted_at, sub.graded_by, sub.score, sub.feedback, sub.graded_at,
                       COALESCE(u.display_name_zh, u.display_name_en, u.username) AS student_name
                  FROM edu_submission sub
                  JOIN app_user u ON u.id = sub.student_id
                 WHERE sub.assignment_id = ?
                 ORDER BY sub.submitted_at DESC
                 LIMIT ? OFFSET ?
                """, this::mapSubmission, assignmentId, limit, offset);
    }

    public long countSubmissions(UUID assignmentId) {
        Long total = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                  FROM edu_submission
                 WHERE assignment_id = ?
                """, Long.class, assignmentId);
        return total == null ? 0 : total;
    }

    private AssignmentRecord mapAssignment(ResultSet rs, int rowNum) throws SQLException {
        return new AssignmentRecord(
                rs.getObject("id", UUID.class),
                rs.getObject("course_id", UUID.class),
                rs.getObject("chapter_id", UUID.class),
                rs.getObject("template_id", UUID.class),
                rs.getString("title"),
                rs.getString("type"),
                rs.getString("description"),
                rs.getBigDecimal("total_score"),
                rs.getObject("deadline", java.time.OffsetDateTime.class),
                rs.getString("status"),
                rs.getObject("created_by", UUID.class),
                rs.getObject("created_at", java.time.OffsetDateTime.class),
                rs.getObject("updated_at", java.time.OffsetDateTime.class),
                rs.getLong("submission_count")
        );
    }

    private SubmissionRecord mapSubmission(ResultSet rs, int rowNum) throws SQLException {
        return new SubmissionRecord(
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
        );
    }

    private static String normalizeType(String value) {
        if (value == null || value.isBlank()) {
            return "HOMEWORK";
        }
        return value.trim();
    }

    private static java.math.BigDecimal normalizeScore(java.math.BigDecimal value) {
        if (value == null || value.signum() < 0) {
            return java.math.BigDecimal.valueOf(100);
        }
        return value;
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
