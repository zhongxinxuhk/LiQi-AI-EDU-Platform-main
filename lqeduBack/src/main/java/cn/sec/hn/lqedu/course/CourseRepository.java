package cn.sec.hn.lqedu.course;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class CourseRepository {
    private static final String COURSE_SELECT = """
            SELECT c.id, c.school_id, c.code, c.name, c.description, c.status, c.created_by,
                   c.created_at, c.updated_at,
                   COUNT(DISTINCT CASE WHEN t.status = 'ACTIVE' THEN t.teacher_id END) AS teacher_count,
                   COUNT(DISTINCT CASE WHEN cc.status = 'ACTIVE' THEN cc.class_id END) AS class_count,
                   COUNT(DISTINCT CASE WHEN cs.status = 'ACTIVE' THEN cs.student_id END) AS student_count
              FROM edu_course c
              LEFT JOIN edu_course_teacher t ON t.course_id = c.id
              LEFT JOIN edu_course_class cc ON cc.course_id = c.id
              LEFT JOIN edu_class_student cs ON cs.class_id = cc.class_id
            """;

    private static final String GROUP_ORDER = """
             GROUP BY c.id
             ORDER BY c.updated_at DESC
            """;

    private final JdbcTemplate jdbcTemplate;

    public CourseRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<CourseRecord> listCourses(String query, String status, int limit, int offset) {
        ArrayList<Object> args = new ArrayList<>();
        String where = buildCourseWhere(query, status, args);
        args.add(limit);
        args.add(offset);
        return jdbcTemplate.query(COURSE_SELECT + where + GROUP_ORDER + " LIMIT ? OFFSET ?",
                this::mapCourse, args.toArray());
    }

    public long countCourses(String query, String status) {
        ArrayList<Object> args = new ArrayList<>();
        String where = buildCourseWhere(query, status, args);
        Long total = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                  FROM edu_course c
                """ + where, Long.class, args.toArray());
        return total == null ? 0 : total;
    }

    /** 教师课程（无上限）：仅聚合 / 计数路径使用；列表接口请用带 limit 的重载。 */
    public List<CourseRecord> listCoursesByTeacher(UUID teacherId) {
        return queryCoursesByTeacher(teacherId, null);
    }

    /** 教师课程（列表口径）：LIMIT 下推 SQL，超限截断最旧（更新倒序），防无界返回。 */
    public List<CourseRecord> listCoursesByTeacher(UUID teacherId, int limit) {
        return queryCoursesByTeacher(teacherId, Math.max(limit, 1));
    }

    private List<CourseRecord> queryCoursesByTeacher(UUID teacherId, Integer limit) {
        String sql = COURSE_SELECT + """
                 JOIN edu_course_teacher own ON own.course_id = c.id
                 WHERE own.teacher_id = ?
                   AND own.status = 'ACTIVE'
                   AND c.status = 'ACTIVE'
                """ + GROUP_ORDER;
        if (limit == null) {
            return jdbcTemplate.query(sql, this::mapCourse, teacherId);
        }
        return jdbcTemplate.query(sql + " LIMIT ?", this::mapCourse, teacherId, limit);
    }

    /** 学生课程（无上限）：仅聚合 / 计数路径使用；列表接口请用带 limit 的重载。 */
    public List<CourseRecord> listCoursesForStudent(UUID studentId) {
        return queryCoursesForStudent(studentId, null);
    }

    /** 学生课程（列表口径）：LIMIT 下推 SQL，超限截断最旧（更新倒序），防无界返回。 */
    public List<CourseRecord> listCoursesForStudent(UUID studentId, int limit) {
        return queryCoursesForStudent(studentId, Math.max(limit, 1));
    }

    private List<CourseRecord> queryCoursesForStudent(UUID studentId, Integer limit) {
        String sql = COURSE_SELECT + """
                 JOIN edu_course_class sc ON sc.course_id = c.id AND sc.status = 'ACTIVE'
                 JOIN edu_class cl ON cl.id = sc.class_id AND cl.status = 'ACTIVE'
                 JOIN edu_class_student st ON st.class_id = cl.id AND st.student_id = ? AND st.status = 'ACTIVE'
                 WHERE c.status = 'ACTIVE'
                """ + GROUP_ORDER;
        if (limit == null) {
            return jdbcTemplate.query(sql, this::mapCourse, studentId);
        }
        return jdbcTemplate.query(sql + " LIMIT ?", this::mapCourse, studentId, limit);
    }

    /** 班级课程（列表口径）：LIMIT 下推 SQL，超限截断最旧（更新倒序），防无界返回。 */
    public List<CourseRecord> listCoursesByClass(UUID classId, int limit) {
        String sql = COURSE_SELECT + """
                 JOIN edu_course_class bc ON bc.course_id = c.id
                 WHERE bc.class_id = ?
                   AND bc.status = 'ACTIVE'
                   AND c.status = 'ACTIVE'
                """ + GROUP_ORDER;
        return jdbcTemplate.query(sql + " LIMIT ?", this::mapCourse, classId, Math.max(limit, 1));
    }

    public Optional<CourseRecord> findCourseById(UUID id) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject(COURSE_SELECT + """
                     WHERE c.id = ?
                    """ + GROUP_ORDER, this::mapCourse, id));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public CourseRecord createCourse(CourseUpsertRequest request, UUID createdBy) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO edu_course (id, school_id, code, name, description, created_by)
                VALUES (?, ?, ?, ?, ?, ?)
                """, id, request.schoolId(), blankToNull(request.code()),
                request.name().trim(), blankToNull(request.description()), createdBy);
        return findCourseById(id).orElseThrow();
    }

    public Optional<CourseRecord> updateCourse(UUID id, CourseUpsertRequest request) {
        int updated = jdbcTemplate.update("""
                UPDATE edu_course
                   SET school_id = ?,
                       code = ?,
                       name = ?,
                       description = ?,
                       updated_at = NOW()
                 WHERE id = ?
                """, request.schoolId(), blankToNull(request.code()),
                request.name().trim(), blankToNull(request.description()), id);
        return updated > 0 ? findCourseById(id) : Optional.empty();
    }

    public Optional<CourseRecord> updateCourseStatus(UUID id, String status) {
        int updated = jdbcTemplate.update("""
                UPDATE edu_course
                   SET status = ?,
                       updated_at = NOW()
                 WHERE id = ?
                """, status, id);
        return updated > 0 ? findCourseById(id) : Optional.empty();
    }

    public void addCourseTeachers(UUID courseId, List<UUID> userIds) {
        for (UUID userId : userIds) {
            jdbcTemplate.update("""
                    INSERT INTO edu_course_teacher (course_id, teacher_id, status)
                    VALUES (?, ?, 'ACTIVE')
                    ON CONFLICT (course_id, teacher_id) DO UPDATE
                       SET status = 'ACTIVE'
                    """, courseId, userId);
        }
    }

    public void removeCourseTeacher(UUID courseId, UUID userId) {
        jdbcTemplate.update("""
                UPDATE edu_course_teacher
                   SET status = 'REMOVED'
                 WHERE course_id = ?
                   AND teacher_id = ?
                """, courseId, userId);
    }

    public boolean teacherOwnsCourse(UUID courseId, UUID teacherId) {
        Boolean exists = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                      FROM edu_course_teacher
                     WHERE course_id = ?
                       AND teacher_id = ?
                       AND status = 'ACTIVE'
                )
                """, Boolean.class, courseId, teacherId);
        return Boolean.TRUE.equals(exists);
    }

    public void addCourseClasses(UUID courseId, List<UUID> classIds) {
        for (UUID classId : classIds) {
            jdbcTemplate.update("""
                    INSERT INTO edu_course_class (course_id, class_id, status)
                    VALUES (?, ?, 'ACTIVE')
                    ON CONFLICT (course_id, class_id) DO UPDATE
                       SET status = 'ACTIVE'
                    """, courseId, classId);
        }
    }

    public void removeCourseClass(UUID courseId, UUID classId) {
        jdbcTemplate.update("""
                UPDATE edu_course_class
                   SET status = 'REMOVED'
                 WHERE course_id = ?
                   AND class_id = ?
                """, courseId, classId);
    }

    public List<CourseTeacherRecord> listTeachersByCourse(UUID courseId) {
        return jdbcTemplate.query("""
                SELECT ct.course_id, ct.teacher_id, ct.role_label, ct.status,
                       COALESCE(u.display_name_zh, u.display_name_en, u.username) AS teacher_name
                  FROM edu_course_teacher ct
                  JOIN app_user u ON u.id = ct.teacher_id
                 WHERE ct.course_id = ?
                   AND ct.status = 'ACTIVE'
                 ORDER BY ct.created_at ASC
                """, this::mapTeacher, courseId);
    }

    public List<CourseClassRecord> listClassesByCourse(UUID courseId) {
        return jdbcTemplate.query("""
                SELECT course_id, class_id, status
                  FROM edu_course_class
                 WHERE course_id = ?
                   AND status = 'ACTIVE'
                 ORDER BY created_at ASC
                """, this::mapClass, courseId);
    }

    public List<CourseTeacherRecord> listTeachersByCourseIds(List<UUID> courseIds) {
        if (courseIds == null || courseIds.isEmpty()) {
            return List.of();
        }
        String placeholders = String.join(", ", Collections.nCopies(courseIds.size(), "?"));
        return jdbcTemplate.query("""
                SELECT ct.course_id, ct.teacher_id, ct.role_label, ct.status,
                       COALESCE(u.display_name_zh, u.display_name_en, u.username) AS teacher_name
                  FROM edu_course_teacher ct
                  JOIN app_user u ON u.id = ct.teacher_id
                 WHERE ct.course_id IN (""" + placeholders + """
                )
                   AND ct.status = 'ACTIVE'
                 ORDER BY ct.created_at ASC
                """, this::mapTeacher, courseIds.toArray());
    }

    public List<CourseClassRecord> listClassesByCourseIds(List<UUID> courseIds) {
        if (courseIds == null || courseIds.isEmpty()) {
            return List.of();
        }
        String placeholders = String.join(", ", Collections.nCopies(courseIds.size(), "?"));
        return jdbcTemplate.query("""
                SELECT course_id, class_id, status
                  FROM edu_course_class
                 WHERE course_id IN (""" + placeholders + """
                )
                   AND status = 'ACTIVE'
                 ORDER BY created_at ASC
                """, this::mapClass, courseIds.toArray());
    }

    private String buildCourseWhere(String query, String status, List<Object> args) {
        List<String> clauses = new ArrayList<>();
        if (query != null && !query.isBlank()) {
            String pattern = "%" + query.trim().toLowerCase() + "%";
            clauses.add("(lower(COALESCE(c.code, '')) LIKE ? OR lower(c.name) LIKE ?)");
            args.add(pattern);
            args.add(pattern);
        }
        if (status != null && !status.isBlank()) {
            clauses.add("c.status = ?");
            args.add(status.trim());
        }
        if (clauses.isEmpty()) {
            return "";
        }
        return " WHERE " + String.join(" AND ", clauses);
    }

    private CourseRecord mapCourse(ResultSet rs, int rowNum) throws SQLException {
        return new CourseRecord(
                rs.getObject("id", UUID.class),
                rs.getObject("school_id", UUID.class),
                rs.getString("code"),
                rs.getString("name"),
                rs.getString("description"),
                rs.getString("status"),
                rs.getObject("created_by", UUID.class),
                rs.getObject("created_at", java.time.OffsetDateTime.class),
                rs.getObject("updated_at", java.time.OffsetDateTime.class),
                rs.getLong("teacher_count"),
                rs.getLong("class_count"),
                rs.getLong("student_count")
        );
    }

    private CourseTeacherRecord mapTeacher(ResultSet rs, int rowNum) throws SQLException {
        return new CourseTeacherRecord(
                rs.getObject("course_id", UUID.class),
                rs.getObject("teacher_id", UUID.class),
                rs.getString("teacher_name"),
                rs.getString("role_label"),
                rs.getString("status")
        );
    }

    private CourseClassRecord mapClass(ResultSet rs, int rowNum) throws SQLException {
        return new CourseClassRecord(
                rs.getObject("course_id", UUID.class),
                rs.getObject("class_id", UUID.class),
                rs.getString("status")
        );
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}