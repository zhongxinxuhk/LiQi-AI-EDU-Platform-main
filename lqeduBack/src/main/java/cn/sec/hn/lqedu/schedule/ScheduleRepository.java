package cn.sec.hn.lqedu.schedule;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 课表时段持久层。
 *
 * <p>可见性规则（学生视角）在 SQL 里一次表达清楚：
 * <ul>
 *   <li><b>班级定向排课</b>（{@code s.class_id} 非空）：学生必须在 {@code s.class_id} 这个班里，
 *       并且课程确实绑定到了这个班；</li>
 *   <li><b>课程统一排课</b>（{@code s.class_id} 为空）：学生所在班级已与课程绑定即可。</li>
 * </ul>
 * 两种情形都要求「课程 ↔ 班级」绑定存在，避免凭一条脏排课把课程泄露给无关学生；
 * 用 {@code EXISTS} 而非 JOIN 是为了避免学生属于多个相关班级时出现重复行。
 */
@Repository
public class ScheduleRepository {

    private final JdbcTemplate jdbcTemplate;

    public ScheduleRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 查询某学生的课表时段。
     *
     * @param studentId 学生 ID
     * @param week      教学周；为 null 时不按周次过滤（返回全部生效时段）
     */
    public List<ScheduleSlotRecord> listForStudent(UUID studentId, Integer week) {
        ArrayList<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder("""
                SELECT s.id,
                       s.course_id,
                       c.code AS course_code,
                       c.name AS course_name,
                       s.class_id,
                       cl.name AS class_name,
                       s.teacher_id,
                       COALESCE(NULLIF(t.display_name_zh, ''), NULLIF(t.display_name_en, ''), t.username) AS teacher_name,
                       s.weekday,
                       s.period,
                       s.room,
                       s.start_week,
                       s.end_week
                  FROM edu_schedule_slot s
                  JOIN edu_course c ON c.id = s.course_id
             LEFT JOIN edu_class cl ON cl.id = s.class_id
             LEFT JOIN app_user t ON t.id = s.teacher_id
                 WHERE s.status = 'ACTIVE'
                """);
        if (week != null) {
            // 教学周过滤：只在 start_week <= week <= end_week 的时段出现在该周课表
            sql.append("""
                       AND ? BETWEEN s.start_week AND s.end_week
                    """);
            args.add(week);
        }
        sql.append("""
                       AND (
                            (s.class_id IS NOT NULL
                             AND EXISTS (SELECT 1 FROM edu_class_student st
                                          WHERE st.class_id = s.class_id
                                            AND st.student_id = ?
                                            AND st.status = 'ACTIVE')
                             AND EXISTS (SELECT 1 FROM edu_course_class sc
                                          WHERE sc.course_id = s.course_id
                                            AND sc.class_id = s.class_id
                                            AND sc.status = 'ACTIVE'))
                         OR (s.class_id IS NULL
                             AND EXISTS (SELECT 1 FROM edu_course_class sc
                                           JOIN edu_class_student st ON st.class_id = sc.class_id
                                          WHERE sc.course_id = s.course_id
                                            AND sc.status = 'ACTIVE'
                                            AND st.student_id = ?
                                            AND st.status = 'ACTIVE'))
                           )
                     ORDER BY s.weekday, s.period
                    """);
        args.add(studentId);
        args.add(studentId);
        return jdbcTemplate.query(sql.toString(), this::mapRecord, args.toArray());
    }

    private ScheduleSlotRecord mapRecord(ResultSet rs, int rowNum) throws SQLException {
        return new ScheduleSlotRecord(
                rs.getObject("id", UUID.class),
                rs.getObject("course_id", UUID.class),
                rs.getString("course_code"),
                rs.getString("course_name"),
                rs.getObject("class_id", UUID.class),
                rs.getString("class_name"),
                rs.getObject("teacher_id", UUID.class),
                rs.getString("teacher_name"),
                rs.getInt("weekday"),
                rs.getInt("period"),
                rs.getString("room"),
                rs.getInt("start_week"),
                rs.getInt("end_week"));
    }
}
