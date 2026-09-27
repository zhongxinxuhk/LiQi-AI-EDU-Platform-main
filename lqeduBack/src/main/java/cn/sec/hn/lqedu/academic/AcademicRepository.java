package cn.sec.hn.lqedu.academic;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class AcademicRepository {
    private final JdbcTemplate jdbcTemplate;

    public AcademicRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<ClassRecord> listClasses(String query, String status, int limit, int offset) {
        ArrayList<Object> args = new ArrayList<>();
        String where = buildClassWhere(query, status, args);
        args.add(limit);
        args.add(offset);
        return jdbcTemplate.query("""
                SELECT c.id, c.school_id, c.department_id, c.major_id, c.code, c.name,
                       c.class_type, c.grade_year, c.join_code, c.join_enabled, c.join_mode, c.status,
                       COUNT(DISTINCT CASE WHEN s.status = 'ACTIVE' THEN s.student_id END) AS student_count,
                       COUNT(DISTINCT CASE WHEN s.status IN ('INVITED_PENDING_STUDENT', 'JOIN_PENDING_TEACHER') THEN s.student_id END) AS pending_student_count,
                       COUNT(DISTINCT t.teacher_id) AS teacher_count
                  FROM edu_class c
                  LEFT JOIN edu_class_student s ON s.class_id = c.id
                  LEFT JOIN edu_class_teacher t ON t.class_id = c.id AND t.status = 'ACTIVE'
                """ + where + """
                 GROUP BY c.id
                 ORDER BY c.updated_at DESC
                 LIMIT ? OFFSET ?
                """, this::mapClass, args.toArray());
    }

    public long countClasses(String query, String status) {
        ArrayList<Object> args = new ArrayList<>();
        String where = buildClassWhere(query, status, args);
        Long total = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                  FROM edu_class c
                """ + where, Long.class, args.toArray());
        return total == null ? 0 : total;
    }

    public List<ClassRecord> listClassesByTeacher(UUID teacherId) {
        return jdbcTemplate.query("""
                SELECT c.id, c.school_id, c.department_id, c.major_id, c.code, c.name,
                       c.class_type, c.grade_year, c.join_code, c.join_enabled, c.join_mode, c.status,
                       COUNT(DISTINCT CASE WHEN s.status = 'ACTIVE' THEN s.student_id END) AS student_count,
                       COUNT(DISTINCT CASE WHEN s.status IN ('INVITED_PENDING_STUDENT', 'JOIN_PENDING_TEACHER') THEN s.student_id END) AS pending_student_count,
                       COUNT(DISTINCT t2.teacher_id) AS teacher_count
                  FROM edu_class c
                  JOIN edu_class_teacher t ON t.class_id = c.id
                  LEFT JOIN edu_class_student s ON s.class_id = c.id
                  LEFT JOIN edu_class_teacher t2 ON t2.class_id = c.id AND t2.status = 'ACTIVE'
                 WHERE t.teacher_id = ?
                   AND t.status = 'ACTIVE'
                   AND c.status = 'ACTIVE'
                 GROUP BY c.id
                 ORDER BY c.updated_at DESC
                """, this::mapClass, teacherId);
    }

    /**
     * 统计某教师名下全部有效班级的<b>去重</b>学生数。
     *
     * <p>供教师教学工作台聚合接口使用。必须去重：同一学生可能同时属于
     * 该教师的多个班级，直接累加 {@code classStudentStats} 会重复计数。
     */
    public long countStudentsByTeacher(UUID teacherId) {
        Long total = jdbcTemplate.queryForObject("""
                SELECT COUNT(DISTINCT s.student_id)
                  FROM edu_class_student s
                  JOIN edu_class_teacher t ON t.class_id = s.class_id AND t.status = 'ACTIVE'
                  JOIN edu_class c ON c.id = s.class_id AND c.status = 'ACTIVE'
                 WHERE t.teacher_id = ?
                   AND s.status = 'ACTIVE'
                """, Long.class, teacherId);
        return total == null ? 0 : total;
    }

    public Optional<ClassRecord> findClassById(UUID id) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT c.id, c.school_id, c.department_id, c.major_id, c.code, c.name,
                           c.class_type, c.grade_year, c.join_code, c.join_enabled, c.join_mode, c.status,
                           COUNT(DISTINCT CASE WHEN s.status = 'ACTIVE' THEN s.student_id END) AS student_count,
                           COUNT(DISTINCT CASE WHEN s.status IN ('INVITED_PENDING_STUDENT', 'JOIN_PENDING_TEACHER') THEN s.student_id END) AS pending_student_count,
                           COUNT(DISTINCT t.teacher_id) AS teacher_count
                      FROM edu_class c
                      LEFT JOIN edu_class_student s ON s.class_id = c.id
                      LEFT JOIN edu_class_teacher t ON t.class_id = c.id AND t.status = 'ACTIVE'
                     WHERE c.id = ?
                     GROUP BY c.id
                    """, this::mapClass, id));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public List<StudentSearchResponse> searchStudents(String query, UUID classId, int limit) {
        ArrayList<Object> args = new ArrayList<>();
        List<String> clauses = new ArrayList<>();
        clauses.add("""
                EXISTS (
                    SELECT 1
                      FROM app_user_role r
                     WHERE r.user_id = u.id
                       AND r.role = 'student'
                )
                """);
        if (query != null && !query.isBlank()) {
            String pattern = "%" + query.trim().toLowerCase() + "%";
            clauses.add("""
                    (
                        lower(u.username) LIKE ?
                     OR lower(COALESCE(u.display_name_zh, '')) LIKE ?
                     OR lower(COALESCE(u.display_name_en, '')) LIKE ?
                     OR lower(COALESCE(u.mobile, '')) LIKE ?
                     OR lower(COALESCE(u.email, '')) LIKE ?
                     OR lower(COALESCE(p.identity_number, '')) LIKE ?
                     OR lower(COALESCE(p.school_name, '')) LIKE ?
                     OR lower(COALESCE(p.college_name, '')) LIKE ?
                     OR lower(COALESCE(p.major_name, '')) LIKE ?
                     OR lower(COALESCE(c.name, '')) LIKE ?
                     OR lower(COALESCE(c.code, '')) LIKE ?
                    )
                    """);
            for (int i = 0; i < 11; i++) {
                args.add(pattern);
            }
        }
        if (classId != null) {
            clauses.add("o.primary_class_id = ?");
            args.add(classId);
        }
        args.add(Math.min(Math.max(limit, 1), 100));
        return jdbcTemplate.query("""
                SELECT u.id AS user_id,
                       u.username,
                       u.display_name_zh,
                       u.display_name_en,
                       p.identity_number,
                       u.mobile,
                       u.email,
                       p.school_name,
                       p.college_name,
                       p.major_name,
                       o.primary_class_id,
                       c.name AS primary_class_name,
                       u.status
                  FROM app_user u
                  LEFT JOIN app_user_profile p ON p.user_id = u.id
                  LEFT JOIN edu_user_org o ON o.user_id = u.id
                  LEFT JOIN edu_class c ON c.id = o.primary_class_id
                 WHERE """ + String.join(" AND ", clauses) + """
                 ORDER BY u.updated_at DESC
                 LIMIT ?
                """, (rs, rowNum) -> new StudentSearchResponse(
                rs.getObject("user_id", UUID.class),
                rs.getString("username"),
                rs.getString("display_name_zh"),
                rs.getString("display_name_en"),
                rs.getString("identity_number"),
                rs.getString("mobile"),
                rs.getString("email"),
                rs.getString("school_name"),
                rs.getString("college_name"),
                rs.getString("major_name"),
                rs.getObject("primary_class_id", UUID.class),
                rs.getString("primary_class_name"),
                rs.getString("status")
        ), args.toArray());
    }

    public ClassRecord createClass(ClassUpsertRequest request) {
        UUID id = UUID.randomUUID();
        String code = blankToNull(request.code());
        String joinCode = code == null ? id.toString().replace("-", "").substring(0, 10) : code;
        jdbcTemplate.update("""
                INSERT INTO edu_class (
                    id, school_id, department_id, major_id, code, name, class_type,
                    grade_year, join_code, join_enabled, join_mode
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, request.schoolId(), request.departmentId(), request.majorId(), code,
                request.name().trim(), normalizeClassType(request.classType()), request.gradeYear(),
                joinCode, normalizeJoinEnabled(request.joinEnabled()), normalizeJoinMode(request.joinMode()));
        return findClassById(id).orElseThrow();
    }

    public Optional<ClassRecord> updateClass(UUID id, ClassUpsertRequest request) {
        int updated = jdbcTemplate.update("""
                UPDATE edu_class
                   SET school_id = ?,
                       department_id = ?,
                       major_id = ?,
                       code = ?,
                       name = ?,
                       class_type = ?,
                       grade_year = ?,
                       join_code = COALESCE(?, join_code),
                       join_enabled = ?,
                       join_mode = ?,
                       updated_at = NOW()
                 WHERE id = ?
                """, request.schoolId(), request.departmentId(), request.majorId(), blankToNull(request.code()),
                request.name().trim(), normalizeClassType(request.classType()), request.gradeYear(),
                blankToNull(request.code()), normalizeJoinEnabled(request.joinEnabled()), normalizeJoinMode(request.joinMode()), id);
        return updated > 0 ? findClassById(id) : Optional.empty();
    }

    public Optional<ClassRecord> updateClassStatus(UUID id, String status) {
        int updated = jdbcTemplate.update("""
                UPDATE edu_class
                   SET status = ?,
                       updated_at = NOW()
                 WHERE id = ?
                """, status, id);
        return updated > 0 ? findClassById(id) : Optional.empty();
    }

    public void inviteStudents(UUID classId, List<UUID> userIds, UUID invitedBy) {
        for (UUID userId : userIds) {
            jdbcTemplate.update("""
                    INSERT INTO edu_class_student (
                        class_id, student_id, status, source, invited_by, requested_at, responded_at
                    )
                    VALUES (?, ?, 'INVITED_PENDING_STUDENT', 'TEACHER_INVITE', ?, NOW(), NULL)
                    ON CONFLICT (class_id, student_id) DO UPDATE
                       SET status = 'INVITED_PENDING_STUDENT',
                           source = 'TEACHER_INVITE',
                           invited_by = EXCLUDED.invited_by,
                           reviewed_by = NULL,
                           requested_at = NOW(),
                           responded_at = NULL,
                           response_message = NULL
                    """, classId, userId, invitedBy);
        }
    }

    public Optional<ClassMembershipRecord> findMembership(UUID classId, UUID studentId) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT class_id, student_id, status, source
                      FROM edu_class_student
                     WHERE class_id = ?
                       AND student_id = ?
                    """, this::mapMembership, classId, studentId));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public Optional<ClassRecord> findClassByJoinCode(String joinCode) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT c.id, c.school_id, c.department_id, c.major_id, c.code, c.name,
                           c.class_type, c.grade_year, c.join_code, c.join_enabled, c.join_mode, c.status,
                           COUNT(DISTINCT CASE WHEN s.status = 'ACTIVE' THEN s.student_id END) AS student_count,
                           COUNT(DISTINCT CASE WHEN s.status IN ('INVITED_PENDING_STUDENT', 'JOIN_PENDING_TEACHER') THEN s.student_id END) AS pending_student_count,
                           COUNT(DISTINCT t.teacher_id) AS teacher_count
                      FROM edu_class c
                      LEFT JOIN edu_class_student s ON s.class_id = c.id
                      LEFT JOIN edu_class_teacher t ON t.class_id = c.id AND t.status = 'ACTIVE'
                     WHERE lower(c.join_code) = lower(?)
                     GROUP BY c.id
                    """, this::mapClass, joinCode));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public ClassMembershipRecord requestJoinByCode(UUID classId, UUID studentId, String status, String source, String message) {
        jdbcTemplate.update("""
                INSERT INTO edu_class_student (
                    class_id, student_id, status, source, request_message, requested_at,
                    responded_at
                )
                VALUES (?, ?, ?, ?, ?, NOW(), CASE WHEN ? = 'ACTIVE' THEN NOW() ELSE NULL END)
                ON CONFLICT (class_id, student_id) DO UPDATE
                   SET status = EXCLUDED.status,
                       source = EXCLUDED.source,
                       request_message = EXCLUDED.request_message,
                       requested_at = NOW(),
                       responded_at = CASE WHEN EXCLUDED.status = 'ACTIVE' THEN NOW() ELSE NULL END,
                       response_message = NULL
                """, classId, studentId, status, source, blankToNull(message), status);
        if ("ACTIVE".equals(status)) {
            markStudentPrimaryClass(classId, studentId);
        }
        return findMembership(classId, studentId).orElseThrow();
    }

    public ClassMembershipRecord acceptInvitation(UUID classId, UUID studentId, String responseMessage) {
        jdbcTemplate.update("""
                UPDATE edu_class_student
                   SET status = 'ACTIVE',
                       response_message = ?,
                       responded_at = NOW()
                 WHERE class_id = ?
                   AND student_id = ?
                   AND status = 'INVITED_PENDING_STUDENT'
                """, blankToNull(responseMessage), classId, studentId);
        markStudentPrimaryClass(classId, studentId);
        return findMembership(classId, studentId).orElseThrow();
    }

    public ClassMembershipRecord rejectInvitation(UUID classId, UUID studentId, String responseMessage) {
        jdbcTemplate.update("""
                UPDATE edu_class_student
                   SET status = 'REJECTED_BY_STUDENT',
                       response_message = ?,
                       responded_at = NOW()
                 WHERE class_id = ?
                   AND student_id = ?
                   AND status = 'INVITED_PENDING_STUDENT'
                """, blankToNull(responseMessage), classId, studentId);
        return findMembership(classId, studentId).orElseThrow();
    }

    public ClassMembershipRecord approveJoinRequest(UUID classId, UUID studentId, UUID reviewedBy, String responseMessage) {
        jdbcTemplate.update("""
                UPDATE edu_class_student
                   SET status = 'ACTIVE',
                       reviewed_by = ?,
                       response_message = ?,
                       responded_at = NOW()
                 WHERE class_id = ?
                   AND student_id = ?
                   AND status = 'JOIN_PENDING_TEACHER'
                """, reviewedBy, blankToNull(responseMessage), classId, studentId);
        markStudentPrimaryClass(classId, studentId);
        return findMembership(classId, studentId).orElseThrow();
    }

    public ClassMembershipRecord rejectJoinRequest(UUID classId, UUID studentId, UUID reviewedBy, String responseMessage) {
        jdbcTemplate.update("""
                UPDATE edu_class_student
                   SET status = 'REJECTED_BY_TEACHER',
                       reviewed_by = ?,
                       response_message = ?,
                       responded_at = NOW()
                 WHERE class_id = ?
                   AND student_id = ?
                   AND status = 'JOIN_PENDING_TEACHER'
                """, reviewedBy, blankToNull(responseMessage), classId, studentId);
        return findMembership(classId, studentId).orElseThrow();
    }

    private void markStudentPrimaryClass(UUID classId, UUID userId) {
        jdbcTemplate.update("""
                INSERT INTO edu_user_org (user_id, primary_class_id)
                VALUES (?, ?)
                ON CONFLICT (user_id) DO UPDATE
                   SET primary_class_id = EXCLUDED.primary_class_id,
                       updated_at = NOW()
                """, userId, classId);
    }

    public void removeStudent(UUID classId, UUID userId) {
        jdbcTemplate.update("""
                UPDATE edu_class_student
                   SET status = 'REMOVED'
                 WHERE class_id = ?
                   AND student_id = ?
                """, classId, userId);
    }

    public void addTeachers(UUID classId, List<UUID> userIds) {
        for (UUID userId : userIds) {
            jdbcTemplate.update("""
                    INSERT INTO edu_class_teacher (class_id, teacher_id, status)
                    VALUES (?, ?, 'ACTIVE')
                    ON CONFLICT (class_id, teacher_id) DO UPDATE
                       SET status = 'ACTIVE'
                    """, classId, userId);
        }
    }

    public boolean teacherOwnsClass(UUID classId, UUID teacherId) {
        Boolean exists = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                      FROM edu_class_teacher
                     WHERE class_id = ?
                       AND teacher_id = ?
                       AND status = 'ACTIVE'
                )
                """, Boolean.class, classId, teacherId);
        return Boolean.TRUE.equals(exists);
    }

    public void removeTeacher(UUID classId, UUID userId) {
        jdbcTemplate.update("""
                UPDATE edu_class_teacher
                   SET status = 'REMOVED'
                 WHERE class_id = ?
                   AND teacher_id = ?
                """, classId, userId);
    }

    public List<ClassStudentRecord> listClassStudents(
            UUID classId, String query, String memberStatus, int limit, int offset) {
        ArrayList<Object> args = new ArrayList<>();
        List<String> clauses = new ArrayList<>();
        clauses.add("s.class_id = ?");
        args.add(classId);
        if (query != null && !query.isBlank()) {
            String pattern = "%" + query.trim().toLowerCase() + "%";
            clauses.add("""
                    (
                        lower(u.username) LIKE ?
                     OR lower(COALESCE(u.display_name_zh, '')) LIKE ?
                     OR lower(COALESCE(u.mobile, '')) LIKE ?
                     OR lower(COALESCE(p.identity_number, '')) LIKE ?
                    )
                    """);
            for (int i = 0; i < 4; i++) {
                args.add(pattern);
            }
        }
        if (memberStatus != null && !memberStatus.isBlank()) {
            clauses.add("s.status = ?");
            args.add(memberStatus.trim());
        }
        args.add(limit);
        args.add(offset);
        return jdbcTemplate.query("""
                SELECT u.id AS student_id,
                       u.username,
                       u.display_name_zh,
                       COALESCE(p.identity_number, '') AS identity_number,
                       u.mobile,
                       u.status AS account_status,
                       s.status AS membership_status,
                       s.requested_at
                  FROM edu_class_student s
                  JOIN app_user u ON u.id = s.student_id
                  LEFT JOIN app_user_profile p ON p.user_id = u.id
                 WHERE """ + String.join(" AND ", clauses) + """
                 ORDER BY CASE WHEN s.status = 'ACTIVE' THEN 0 ELSE 1 END, s.requested_at ASC
                 LIMIT ? OFFSET ?
                """, this::mapClassStudent, args.toArray());
    }

    public long countClassStudents(UUID classId, String query, String memberStatus) {
        ArrayList<Object> args = new ArrayList<>();
        List<String> clauses = new ArrayList<>();
        clauses.add("s.class_id = ?");
        args.add(classId);
        if (query != null && !query.isBlank()) {
            String pattern = "%" + query.trim().toLowerCase() + "%";
            clauses.add("""
                    (
                        lower(u.username) LIKE ?
                     OR lower(COALESCE(u.display_name_zh, '')) LIKE ?
                     OR lower(COALESCE(u.mobile, '')) LIKE ?
                     OR lower(COALESCE(p.identity_number, '')) LIKE ?
                    )
                    """);
            for (int i = 0; i < 4; i++) {
                args.add(pattern);
            }
        }
        if (memberStatus != null && !memberStatus.isBlank()) {
            clauses.add("s.status = ?");
            args.add(memberStatus.trim());
        }
        Long total = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                  FROM edu_class_student s
                  JOIN app_user u ON u.id = s.student_id
                  LEFT JOIN app_user_profile p ON p.user_id = u.id
                 WHERE """ + String.join(" AND ", clauses), Long.class, args.toArray());
        return total == null ? 0 : total;
    }

    public ClassStudentStats classStudentStats(UUID classId) {
        return jdbcTemplate.queryForObject("""
                SELECT COUNT(DISTINCT CASE WHEN s.status = 'ACTIVE' THEN s.student_id END) AS member_count,
                       COUNT(DISTINCT CASE WHEN s.status IN ('INVITED_PENDING_STUDENT', 'JOIN_PENDING_TEACHER')
                                THEN s.student_id END) AS pending_count,
                       COUNT(DISTINCT CASE WHEN u.status = 'ACTIVE' THEN s.student_id END) AS active_accounts,
                       COUNT(DISTINCT CASE WHEN u.status = 'FROZEN' THEN s.student_id END) AS frozen_accounts,
                       COUNT(DISTINCT CASE WHEN NOT EXISTS (
                           SELECT 1
                             FROM audit_log l
                            WHERE l.actor_user_id = s.student_id
                              AND l.event_type = 'LOGIN'
                              AND l.success = TRUE
                       ) THEN s.student_id END) AS never_logged_in
                  FROM edu_class_student s
                  JOIN app_user u ON u.id = s.student_id
                 WHERE s.class_id = ?
                """, (rs, rowNum) -> new ClassStudentStats(
                rs.getLong("member_count"),
                rs.getLong("pending_count"),
                rs.getLong("active_accounts"),
                rs.getLong("frozen_accounts"),
                rs.getLong("never_logged_in")
        ), classId);
    }

    private ClassStudentRecord mapClassStudent(ResultSet rs, int rowNum) throws SQLException {
        return new ClassStudentRecord(
                rs.getObject("student_id", UUID.class),
                rs.getString("username"),
                rs.getString("display_name_zh"),
                rs.getString("identity_number"),
                rs.getString("mobile"),
                rs.getString("account_status"),
                rs.getString("membership_status"),
                rs.getObject("requested_at", java.time.OffsetDateTime.class)
        );
    }

    private String buildClassWhere(String query, String status, List<Object> args) {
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

    private ClassRecord mapClass(ResultSet rs, int rowNum) throws SQLException {
        return new ClassRecord(
                rs.getObject("id", UUID.class),
                rs.getObject("school_id", UUID.class),
                rs.getObject("department_id", UUID.class),
                rs.getObject("major_id", UUID.class),
                rs.getString("code"),
                rs.getString("name"),
                rs.getString("class_type"),
                (Integer) rs.getObject("grade_year"),
                rs.getString("join_code"),
                rs.getBoolean("join_enabled"),
                rs.getString("join_mode"),
                rs.getString("status"),
                rs.getLong("student_count"),
                rs.getLong("pending_student_count"),
                rs.getLong("teacher_count")
        );
    }

    private ClassMembershipRecord mapMembership(ResultSet rs, int rowNum) throws SQLException {
        return new ClassMembershipRecord(
                rs.getObject("class_id", UUID.class),
                rs.getObject("student_id", UUID.class),
                rs.getString("status"),
                rs.getString("source")
        );
    }

    private static String normalizeClassType(String value) {
        if (value == null || value.isBlank()) {
            return "TEACHING";
        }
        return value.trim();
    }

    private static boolean normalizeJoinEnabled(Boolean value) {
        return value == null || value;
    }

    private static String normalizeJoinMode(String value) {
        if (value == null || value.isBlank()) {
            return "TEACHER_APPROVAL";
        }
        return value.trim();
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
