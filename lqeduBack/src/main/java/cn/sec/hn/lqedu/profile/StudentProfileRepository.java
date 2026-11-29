package cn.sec.hn.lqedu.profile;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

/**
 * 学生学业聚合持久层。
 *
 * <p>只做「按学生聚合成绩」这一件事。在学课程数不走这里，而是复用
 * {@code CourseRepository#listCoursesForStudent} —— 那条 SQL 已经正确表达了
 * 「课程 ↔ 班级 ↔ 学生」的可见性规则，重复写一份必然会漂移。
 *
 * <p>归属校验不在这里，见 {@code StudentProfileService#requireStudent}：
 * 持久层不做权限判断，避免出现「换个查询入口就绕过校验」的口子。
 */
@Repository
public class StudentProfileRepository {

    private final JdbcTemplate jdbcTemplate;

    public StudentProfileRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 逐课程聚合学生本人的成绩。
     *
     * <p>{@code WHERE s.student_id = ?} 是唯一的数据边界：学生只能看到自己的成绩，
     * 这里不接受任何其它维度的过滤条件。
     *
     * <p><b>分母必须用 {@code FILTER (WHERE s.score IS NOT NULL)} 收窄</b>：
     * {@code SUM(a.total_score)} 会连带统计「已提交但还没批改」的作业满分，
     * 而分子 {@code SUM(s.score)} 只含已评分得分 —— 不过滤就会把均分系统性压低，
     * 且「有 1 份待批改」会莫名拉低整门课的成绩。评分覆盖率越低，偏差越大。
     */
    public List<CourseGradeRecord> listCourseGrades(UUID studentId) {
        return jdbcTemplate.query("""
                SELECT c.id   AS course_id,
                       c.code AS course_code,
                       c.name AS course_name,
                       COUNT(s.id)    AS submitted_count,
                       COUNT(s.score) AS graded_count,
                       COALESCE(SUM(s.score) FILTER (WHERE s.score IS NOT NULL), 0)       AS score_sum,
                       COALESCE(SUM(a.total_score) FILTER (WHERE s.score IS NOT NULL), 0) AS total_sum
                  FROM edu_submission s
                  JOIN edu_assignment a ON a.id = s.assignment_id
                  JOIN edu_course c     ON c.id = a.course_id
                 WHERE s.student_id = ?
              GROUP BY c.id, c.code, c.name
              ORDER BY c.name
                """, this::mapCourseGrade, studentId);
    }

    public record ExamGradeTotals(UUID courseId, String courseCode, String courseName, int gradedCount,
                                  BigDecimal scoreSum, BigDecimal totalSum) {
    }

    /** 已发布的本人成绩；同一学生有多个授权班级时，EXISTS 保证每次考试只计一次。 */
    public List<ExamGradeTotals> listExamGrades(UUID studentId) {
        return jdbcTemplate.query("""
                SELECT c.id, c.code, c.name, COUNT(*) AS graded_count,
                       SUM(s.score) AS score_sum, SUM(e.total_score) AS total_sum
                  FROM edu_exam_submission s
                  JOIN edu_exam e ON e.id = s.exam_id
                  JOIN edu_course c ON c.id = e.course_id
                 WHERE s.student_id = ? AND e.status IN ('PUBLISHED', 'CLOSED')
                   AND s.status IN ('AUTO_GRADED', 'GRADED') AND s.score IS NOT NULL
                   AND EXISTS (
                       SELECT 1 FROM edu_course_class cc
                       JOIN edu_class cl ON cl.id = cc.class_id AND cl.status = 'ACTIVE'
                       JOIN edu_class_student st ON st.class_id = cc.class_id AND st.status = 'ACTIVE'
                       WHERE cc.course_id = c.id AND cc.status = 'ACTIVE' AND st.student_id = s.student_id
                   )
                 GROUP BY c.id, c.code, c.name
                 ORDER BY c.name, c.id
                """, (rs, rowNum) -> new ExamGradeTotals(rs.getObject("id", UUID.class),
                rs.getString("code"), rs.getString("name"), rs.getInt("graded_count"),
                rs.getBigDecimal("score_sum"), rs.getBigDecimal("total_sum")), studentId);
    }

    private CourseGradeRecord mapCourseGrade(ResultSet rs, int rowNum) throws SQLException {
        return new CourseGradeRecord(
                rs.getObject("course_id", UUID.class),
                rs.getString("course_code"),
                rs.getString("course_name"),
                rs.getInt("submitted_count"),
                rs.getInt("graded_count"),
                rs.getBigDecimal("score_sum"),
                rs.getBigDecimal("total_sum"));
    }
}
