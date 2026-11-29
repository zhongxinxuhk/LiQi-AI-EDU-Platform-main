package cn.sec.hn.lqedu.analytics;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;

@Repository
public class AnalyticsRepository {
    private final JdbcTemplate jdbcTemplate;

    public AnalyticsRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public record AssignmentStatsRow(
            UUID assignmentId, UUID courseId, String title, long submissionCount, long gradedCount,
            BigDecimal averageScore, BigDecimal highestScore, BigDecimal lowestScore) {
    }

    public record BandRow(String band, int count) {
    }

    public long countPublishedAssignments(UUID courseId) {
        Long total = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                  FROM edu_assignment
                 WHERE course_id = ?
                   AND status = 'PUBLISHED'
                """, Long.class, courseId);
        return total == null ? 0 : total;
    }

    /** 先按课程分别聚合作业和已发布考试，再关联去重的正式成员名册。 */
    public List<GradebookRow> listGradebook(UUID courseId) {
        return jdbcTemplate.query("""
                WITH roster AS (
                    SELECT DISTINCT st.student_id
                      FROM edu_course_class cc
                      JOIN edu_class cl ON cl.id = cc.class_id AND cl.status = 'ACTIVE'
                      JOIN edu_class_student st ON st.class_id = cl.id AND st.status = 'ACTIVE'
                     WHERE cc.course_id = ? AND cc.status = 'ACTIVE'
                ), assignments AS (
                    SELECT s.student_id, COUNT(*) AS submission_count, COUNT(s.score) AS graded_count,
                           AVG(s.score) AS average_score
                      FROM edu_assignment a JOIN edu_submission s ON s.assignment_id = a.id
                     WHERE a.course_id = ? AND a.status = 'PUBLISHED'
                     GROUP BY s.student_id
                ), exams AS (
                    SELECT s.student_id, COUNT(*) AS graded_count,
                           SUM(s.score) * 100 / NULLIF(SUM(e.total_score), 0) AS average_score
                      FROM edu_exam e JOIN edu_exam_submission s ON s.exam_id = e.id
                     WHERE e.course_id = ? AND e.status IN ('PUBLISHED', 'CLOSED')
                       AND s.status IN ('AUTO_GRADED', 'GRADED') AND s.score IS NOT NULL
                     GROUP BY s.student_id
                )
                SELECT u.id AS student_id,
                       COALESCE(u.display_name_zh, u.display_name_en, u.username) AS student_name,
                       u.username,
                       COALESCE(a.submission_count, 0) AS submission_count,
                       COALESCE(a.graded_count, 0) AS graded_count, a.average_score,
                       COALESCE(e.graded_count, 0) AS exam_graded_count, e.average_score AS exam_average_score
                  FROM roster r JOIN app_user u ON u.id = r.student_id
                  LEFT JOIN assignments a ON a.student_id = r.student_id
                  LEFT JOIN exams e ON e.student_id = r.student_id
                 ORDER BY student_name, u.id
                """, (rs, rowNum) -> new GradebookRow(
                rs.getObject("student_id", UUID.class),
                rs.getString("student_name"),
                rs.getString("username"),
                rs.getLong("submission_count"),
                rs.getLong("graded_count"),
                0,
                scale(rs.getBigDecimal("average_score")),
                rs.getLong("exam_graded_count"),
                scale(rs.getBigDecimal("exam_average_score"))
        ), courseId, courseId, courseId);
    }

    public AssignmentStatsRow assignmentStats(UUID assignmentId) {
        return jdbcTemplate.queryForObject("""
                SELECT a.id AS assignment_id,
                       a.course_id,
                       a.title,
                       COUNT(sub.id) AS submission_count,
                       COUNT(sub.score) AS graded_count,
                       AVG(sub.score) AS average_score,
                       MAX(sub.score) AS highest_score,
                       MIN(sub.score) AS lowest_score
                  FROM edu_assignment a
                  LEFT JOIN edu_submission sub ON sub.assignment_id = a.id
                 WHERE a.id = ?
                 GROUP BY a.id, a.course_id, a.title
                """, (rs, rowNum) -> new AssignmentStatsRow(
                rs.getObject("assignment_id", UUID.class),
                rs.getObject("course_id", UUID.class),
                rs.getString("title"),
                rs.getLong("submission_count"),
                rs.getLong("graded_count"),
                scale(rs.getBigDecimal("average_score")),
                scale(rs.getBigDecimal("highest_score")),
                scale(rs.getBigDecimal("lowest_score"))
        ), assignmentId);
    }

    public List<BandRow> scoreBands(UUID assignmentId) {
        return jdbcTemplate.query("""
                SELECT CASE
                         WHEN score IS NULL THEN '未评分'
                         WHEN score < 60 THEN '0-59'
                         WHEN score < 70 THEN '60-69'
                         WHEN score < 80 THEN '70-79'
                         WHEN score < 90 THEN '80-89'
                         ELSE '90-100'
                       END AS band,
                       COUNT(*) AS cnt
                  FROM edu_submission
                 WHERE assignment_id = ?
                 GROUP BY band
                 ORDER BY band ASC
                """, (rs, rowNum) -> new BandRow(rs.getString("band"), rs.getInt("cnt")), assignmentId);
    }

    /** 未提交名单：授权班级的正式成员中，对该作业没有任何提交记录的学生。 */
    public List<MissingStudentResponse.StudentEntry> listMissingStudents(UUID assignmentId) {
        return jdbcTemplate.query("""
                SELECT u.id AS student_id,
                       COALESCE(u.display_name_zh, u.display_name_en, u.username) AS student_name,
                       u.username
                  FROM edu_assignment a
                  JOIN edu_course_class cc ON cc.course_id = a.course_id AND cc.status = 'ACTIVE'
                  JOIN edu_class cl ON cl.id = cc.class_id AND cl.status = 'ACTIVE'
                  JOIN edu_class_student st ON st.class_id = cl.id AND st.status = 'ACTIVE'
                  JOIN app_user u ON u.id = st.student_id
                 WHERE a.id = ?
                   AND NOT EXISTS (
                       SELECT 1
                         FROM edu_submission sub
                        WHERE sub.assignment_id = a.id
                          AND sub.student_id = u.id
                   )
                 ORDER BY student_name ASC
                """, (rs, rowNum) -> new MissingStudentResponse.StudentEntry(
                rs.getObject("student_id", UUID.class),
                rs.getString("student_name"),
                rs.getString("username")
        ), assignmentId);
    }

    /** 学生个人课程学情：已发布作业与本人的提交/得分。 */
    public List<StudentCourseAnalyticsResponse.AssignmentProgress> listStudentProgress(
            UUID courseId, UUID studentId) {
        return jdbcTemplate.query("""
                SELECT a.id AS assignment_id,
                       a.title,
                       a.total_score,
                       sub.score AS my_score,
                       sub.status AS submission_status
                  FROM edu_assignment a
                  LEFT JOIN edu_submission sub
                         ON sub.assignment_id = a.id AND sub.student_id = ?
                 WHERE a.course_id = ?
                   AND a.status = 'PUBLISHED'
                 ORDER BY a.created_at ASC
                """, (rs, rowNum) -> new StudentCourseAnalyticsResponse.AssignmentProgress(
                rs.getObject("assignment_id", UUID.class),
                rs.getString("title"),
                rs.getBigDecimal("total_score"),
                rs.getObject("my_score") != null,
                scale(rs.getBigDecimal("my_score")),
                rs.getString("submission_status")
        ), studentId, courseId);
    }

    private static BigDecimal scale(BigDecimal value) {
        if (value == null) {
            return null;
        }
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
