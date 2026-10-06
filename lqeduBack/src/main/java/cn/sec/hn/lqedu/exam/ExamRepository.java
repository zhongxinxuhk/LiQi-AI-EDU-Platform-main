package cn.sec.hn.lqedu.exam;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

/**
 * 考试持久层（学生视角，只读）。
 *
 * <p>可见性规则在 SQL 里一次表达清楚：考试非 {@code DRAFT}，且其课程绑定到学生所在班级
 * （两侧均为 {@code ACTIVE}）。用 {@code EXISTS} 而非 JOIN，避免学生属于多个相关班级时
 * 出现重复行 —— 口径与课表（{@link cn.sec.hn.lqedu.schedule.ScheduleRepository}）一致。
 *
 * <p>学生视角状态由 {@code CASE} 推导（时间窗 + 本人提交），排序把「进行中」排最前、
 * 之后依次为「即将开始 / 待评分 / 已完成」，同档内按开考时间升序。
 */
@Repository
public class ExamRepository {

    private final JdbcTemplate jdbcTemplate;

    public ExamRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 查询某学生可见的考试（含学生视角状态）。 */
    public List<ExamRecord> listForStudent(UUID studentId) {
        return jdbcTemplate.query("""
                SELECT t.id, t.title, t.duration_minutes, t.total_score, t.start_at, t.score, t.student_status
                  FROM (
                        SELECT e.id,
                               e.title,
                               e.duration_minutes,
                               e.total_score,
                               e.start_at,
                               s.score,
                               CASE
                                   WHEN s.id IS NULL AND e.status = 'CLOSED' THEN 'COMPLETED'
                                   WHEN s.id IS NULL AND e.start_at IS NOT NULL AND NOW() < e.start_at THEN 'UPCOMING'
                                   WHEN s.id IS NULL AND e.end_at IS NOT NULL AND NOW() > e.end_at THEN 'COMPLETED'
                                   WHEN s.id IS NULL THEN 'IN_PROGRESS'
                                   WHEN s.score IS NOT NULL THEN 'COMPLETED'
                                   ELSE 'GRADING'
                               END AS student_status
                          FROM edu_exam e
                     LEFT JOIN edu_exam_submission s
                            ON s.exam_id = e.id
                           AND s.student_id = ?
                         WHERE e.status IN ('PUBLISHED', 'CLOSED')
                           AND EXISTS (SELECT 1
                                         FROM edu_course_class cc
                                         JOIN edu_class_student cs ON cs.class_id = cc.class_id
                                        WHERE cc.course_id = e.course_id
                                          AND cc.status = 'ACTIVE'
                                          AND cs.student_id = ?
                                          AND cs.status = 'ACTIVE')
                       ) t
                 ORDER BY CASE t.student_status
                              WHEN 'IN_PROGRESS' THEN 0
                              WHEN 'UPCOMING' THEN 1
                              WHEN 'GRADING' THEN 2
                              ELSE 3
                          END,
                          t.start_at ASC NULLS FIRST,
                          t.id
                """, this::mapRecord, studentId, studentId);
    }

    private ExamRecord mapRecord(ResultSet rs, int rowNum) throws SQLException {
        return new ExamRecord(
                rs.getObject("id", UUID.class),
                rs.getString("title"),
                rs.getInt("duration_minutes"),
                rs.getBigDecimal("total_score"),
                rs.getObject("start_at", java.time.OffsetDateTime.class),
                rs.getBigDecimal("score"),
                StudentExamStatus.valueOf(rs.getString("student_status")));
    }
}
