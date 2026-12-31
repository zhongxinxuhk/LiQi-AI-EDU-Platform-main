package cn.sec.hn.lqedu.academic;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class AcademicCourseRepository {

    public record CourseRow(
            UUID id,
            String code,
            String title,
            String semester,
            BigDecimal credits,
            int hours,
            String description,
            UUID teacherId,
            String status,
            long chapterCount,
            long classCount,
            Instant updatedAt
    ) {}

    public record ChapterRow(
            UUID id,
            UUID courseId,
            int sortOrder,
            String title,
            String summary,
            String labTemplateId,
            String resourceUrl,
            Instant updatedAt
    ) {}

    public record ScheduleRow(
            UUID id,
            UUID courseId,
            String courseCode,
            String courseTitle,
            UUID classId,
            String className,
            UUID teacherId,
            int weekday,
            int slotIndex,
            int startWeek,
            int endWeek,
            String room,
            String semester
    ) {}

    public record StudentClassSummary(
            UUID classId,
            String classCode,
            String className,
            String joinCode,
            String membershipStatus,
            String source,
            Instant requestedAt
    ) {}

    private final JdbcTemplate jdbcTemplate;

    public AcademicCourseRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<CourseRow> listCourses(String q, String semester, String status, UUID teacherId, int limit, int offset) {
        ArrayList<Object> args = new ArrayList<>();
        String where = buildCourseWhere(q, semester, status, teacherId, args);
        args.add(limit);
        args.add(offset);
        return jdbcTemplate.query("""
                SELECT c.id, c.code, c.title, c.semester, c.credits, c.hours, c.description,
                       c.teacher_id, c.status, c.updated_at,
                       (SELECT COUNT(*) FROM edu_course_chapter ch WHERE ch.course_id = c.id) AS chapter_count,
                       (SELECT COUNT(*) FROM edu_course_class cc WHERE cc.course_id = c.id) AS class_count
                  FROM edu_course c
                """ + where + """
                 ORDER BY c.updated_at DESC
                 LIMIT ? OFFSET ?
                """, this::mapCourse, args.toArray());
    }

    public long countCourses(String q, String semester, String status, UUID teacherId) {
        ArrayList<Object> args = new ArrayList<>();
        String where = buildCourseWhere(q, semester, status, teacherId, args);
        Long total = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM edu_course c" + where, Long.class, args.toArray());
        return total == null ? 0L : total;
    }

    public Optional<CourseRow> findCourseById(UUID id) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT c.id, c.code, c.title, c.semester, c.credits, c.hours, c.description,
                           c.teacher_id, c.status, c.updated_at,
                           (SELECT COUNT(*) FROM edu_course_chapter ch WHERE ch.course_id = c.id) AS chapter_count,
                           (SELECT COUNT(*) FROM edu_course_class cc WHERE cc.course_id = c.id) AS class_count
                      FROM edu_course c
                     WHERE c.id = ?
                    """, this::mapCourse, id));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public UUID insertCourse(
            String code,
            String title,
            String semester,
            BigDecimal credits,
            int hours,
            String description,
            UUID teacherId,
            String status
    ) {
        UUID id = UUID.randomUUID();
        Timestamp now = Timestamp.from(Instant.now());
        jdbcTemplate.update("""
                INSERT INTO edu_course (
                    id, code, title, semester, credits, hours, description, teacher_id, status, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, code, title, semester, credits, hours, description, teacherId, status, now, now);
        return id;
    }

    public int updateCourse(
            UUID id,
            String code,
            String title,
            String semester,
            BigDecimal credits,
            int hours,
            String description,
            UUID teacherId,
            String status
    ) {
        return jdbcTemplate.update("""
                UPDATE edu_course
                   SET code = ?,
                       title = ?,
                       semester = ?,
                       credits = ?,
                       hours = ?,
                       description = ?,
                       teacher_id = ?,
                       status = ?,
                       updated_at = ?
                 WHERE id = ?
                """, code, title, semester, credits, hours, description, teacherId, status, Timestamp.from(Instant.now()), id);
    }

    public int deleteCourse(UUID id) {
        return jdbcTemplate.update("DELETE FROM edu_course WHERE id = ?", id);
    }

    public void replaceCourseClasses(UUID courseId, List<UUID> classIds) {
        jdbcTemplate.update("DELETE FROM edu_course_class WHERE course_id = ?", courseId);
        if (classIds == null || classIds.isEmpty()) {
            return;
        }
        Timestamp now = Timestamp.from(Instant.now());
        for (UUID classId : classIds) {
            if (classId != null) {
                jdbcTemplate.update(
                        "INSERT INTO edu_course_class (course_id, class_id, created_at) VALUES (?, ?, ?)",
                        courseId, classId, now
                );
            }
        }
    }

    public List<UUID> listCourseClassIds(UUID courseId) {
        return jdbcTemplate.query(
                "SELECT class_id FROM edu_course_class WHERE course_id = ? ORDER BY created_at ASC",
                (rs, rowNum) -> rs.getObject("class_id", UUID.class),
                courseId
        );
    }

    public List<ChapterRow> listChapters(UUID courseId) {
        return jdbcTemplate.query("""
                SELECT id, course_id, sort_order, title, summary, lab_template_id, resource_url, updated_at
                  FROM edu_course_chapter
                 WHERE course_id = ?
                 ORDER BY sort_order ASC, created_at ASC
                """, this::mapChapter, courseId);
    }

    public ChapterRow insertChapter(UUID courseId, int sortOrder, String title, String summary, String labTemplateId, String resourceUrl) {
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();
        Timestamp ts = Timestamp.from(now);
        jdbcTemplate.update("""
                INSERT INTO edu_course_chapter (
                    id, course_id, sort_order, title, summary, lab_template_id, resource_url, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, courseId, sortOrder, title, summary, labTemplateId, resourceUrl, ts, ts);
        return new ChapterRow(id, courseId, sortOrder, title, summary, labTemplateId, resourceUrl, now);
    }

    public Optional<ChapterRow> updateChapter(
            UUID courseId,
            UUID chapterId,
            int sortOrder,
            String title,
            String summary,
            String labTemplateId,
            String resourceUrl
    ) {
        Instant now = Instant.now();
        int updated = jdbcTemplate.update("""
                UPDATE edu_course_chapter
                   SET sort_order = ?,
                       title = ?,
                       summary = ?,
                       lab_template_id = ?,
                       resource_url = ?,
                       updated_at = ?
                 WHERE id = ? AND course_id = ?
                """, sortOrder, title, summary, labTemplateId, resourceUrl, Timestamp.from(now), chapterId, courseId);
        if (updated == 0) {
            return Optional.empty();
        }
        return Optional.of(new ChapterRow(chapterId, courseId, sortOrder, title, summary, labTemplateId, resourceUrl, now));
    }

    public int deleteChapter(UUID courseId, UUID chapterId) {
        return jdbcTemplate.update("DELETE FROM edu_course_chapter WHERE id = ? AND course_id = ?", chapterId, courseId);
    }

    public boolean hasClassScheduleConflict(UUID classId, String semester, int weekday, int slotIndex, int startWeek, int endWeek) {
        if (classId == null) {
            return false;
        }
        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                  FROM edu_course_schedule
                 WHERE class_id = ?
                   AND semester = ?
                   AND weekday = ?
                   AND slot_index = ?
                   AND start_week <= ?
                   AND end_week >= ?
                """, Long.class, classId, semester, weekday, slotIndex, endWeek, startWeek);
        return count != null && count > 0;
    }

    public UUID insertSchedule(
            UUID courseId,
            UUID classId,
            UUID teacherId,
            int weekday,
            int slotIndex,
            int startWeek,
            int endWeek,
            String room,
            String semester
    ) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO edu_course_schedule (
                    id, course_id, class_id, teacher_id, weekday, slot_index, start_week, end_week, room, semester, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, courseId, classId, teacherId, weekday, slotIndex, startWeek, endWeek, room, semester, Timestamp.from(Instant.now()));
        return id;
    }

    public List<ScheduleRow> listSchedules(UUID courseId, UUID classId, UUID teacherId, UUID studentId, String semester) {
        ArrayList<Object> args = new ArrayList<>();
        List<String> clauses = new ArrayList<>();
        if (courseId != null) {
            clauses.add("s.course_id = ?");
            args.add(courseId);
        }
        if (classId != null) {
            clauses.add("s.class_id = ?");
            args.add(classId);
        }
        if (teacherId != null) {
            clauses.add("s.teacher_id = ?");
            args.add(teacherId);
        }
        if (semester != null && !semester.isBlank()) {
            clauses.add("s.semester = ?");
            args.add(semester.trim());
        }
        if (studentId != null) {
            clauses.add("""
                    EXISTS (
                        SELECT 1
                          FROM edu_class_student cs
                         WHERE cs.class_id = s.class_id
                           AND cs.student_id = ?
                           AND cs.status = 'ACTIVE'
                    )
                    """);
            args.add(studentId);
        }
        String where = clauses.isEmpty() ? "" : " WHERE " + String.join(" AND ", clauses);
        return jdbcTemplate.query("""
                SELECT s.id, s.course_id, c.code AS course_code, c.title AS course_title,
                       s.class_id, cls.name AS class_name, s.teacher_id,
                       s.weekday, s.slot_index, s.start_week, s.end_week, s.room, s.semester
                  FROM edu_course_schedule s
                  JOIN edu_course c ON c.id = s.course_id
                  LEFT JOIN edu_class cls ON cls.id = s.class_id
                """ + where + """
                 ORDER BY s.weekday ASC, s.slot_index ASC, s.start_week ASC
                """, this::mapSchedule, args.toArray());
    }

    public int deleteSchedule(UUID id) {
        return jdbcTemplate.update("DELETE FROM edu_course_schedule WHERE id = ?", id);
    }

    public List<StudentClassSummary> listClassesByStudent(UUID studentId) {
        return jdbcTemplate.query("""
                SELECT c.id AS class_id, c.code AS class_code, c.name AS class_name, c.join_code,
                       cs.status AS membership_status, cs.source, cs.requested_at
                  FROM edu_class_student cs
                  JOIN edu_class c ON c.id = cs.class_id
                 WHERE cs.student_id = ?
                 ORDER BY cs.requested_at DESC
                """, (rs, rowNum) -> {
            Timestamp ts = rs.getTimestamp("requested_at");
            return new StudentClassSummary(
                    rs.getObject("class_id", UUID.class),
                    rs.getString("class_code"),
                    rs.getString("class_name"),
                    rs.getString("join_code"),
                    rs.getString("membership_status"),
                    rs.getString("source"),
                    ts == null ? Instant.now() : ts.toInstant()
            );
        }, studentId);
    }

    public boolean canStudentAccessCourse(UUID studentId, String courseCode) {
        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                  FROM edu_class_student cs
                  JOIN edu_course_class cc ON cc.class_id = cs.class_id
                  JOIN edu_course c ON c.id = cc.course_id
                 WHERE cs.student_id = ?
                   AND cs.status = 'ACTIVE'
                   AND lower(c.code) = lower(?)
                   AND c.status <> 'ARCHIVED'
                """, Long.class, studentId, courseCode);
        return count != null && count > 0;
    }

    private String buildCourseWhere(String q, String semester, String status, UUID teacherId, List<Object> args) {
        List<String> clauses = new ArrayList<>();
        if (q != null && !q.isBlank()) {
            String pattern = "%" + q.trim().toLowerCase() + "%";
            clauses.add("(lower(c.code) LIKE ? OR lower(c.title) LIKE ? OR lower(COALESCE(c.description, '')) LIKE ?)");
            args.add(pattern);
            args.add(pattern);
            args.add(pattern);
        }
        if (semester != null && !semester.isBlank()) {
            clauses.add("c.semester = ?");
            args.add(semester.trim());
        }
        if (status != null && !status.isBlank()) {
            clauses.add("c.status = ?");
            args.add(status.trim());
        }
        if (teacherId != null) {
            clauses.add("c.teacher_id = ?");
            args.add(teacherId);
        }
        return clauses.isEmpty() ? "" : " WHERE " + String.join(" AND ", clauses);
    }

    private CourseRow mapCourse(ResultSet rs, int rowNum) throws SQLException {
        Timestamp ts = rs.getTimestamp("updated_at");
        return new CourseRow(
                rs.getObject("id", UUID.class),
                rs.getString("code"),
                rs.getString("title"),
                rs.getString("semester"),
                rs.getBigDecimal("credits"),
                rs.getInt("hours"),
                rs.getString("description"),
                rs.getObject("teacher_id", UUID.class),
                rs.getString("status"),
                rs.getLong("chapter_count"),
                rs.getLong("class_count"),
                ts == null ? Instant.now() : ts.toInstant()
        );
    }

    private ChapterRow mapChapter(ResultSet rs, int rowNum) throws SQLException {
        Timestamp ts = rs.getTimestamp("updated_at");
        return new ChapterRow(
                rs.getObject("id", UUID.class),
                rs.getObject("course_id", UUID.class),
                rs.getInt("sort_order"),
                rs.getString("title"),
                rs.getString("summary"),
                rs.getString("lab_template_id"),
                rs.getString("resource_url"),
                ts == null ? Instant.now() : ts.toInstant()
        );
    }

    private ScheduleRow mapSchedule(ResultSet rs, int rowNum) throws SQLException {
        return new ScheduleRow(
                rs.getObject("id", UUID.class),
                rs.getObject("course_id", UUID.class),
                rs.getString("course_code"),
                rs.getString("course_title"),
                rs.getObject("class_id", UUID.class),
                rs.getString("class_name"),
                rs.getObject("teacher_id", UUID.class),
                rs.getInt("weekday"),
                rs.getInt("slot_index"),
                rs.getInt("start_week"),
                rs.getInt("end_week"),
                rs.getString("room"),
                rs.getString("semester")
        );
    }
}
