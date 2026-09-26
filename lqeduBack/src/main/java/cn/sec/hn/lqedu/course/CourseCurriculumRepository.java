package cn.sec.hn.lqedu.course;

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
public class CourseCurriculumRepository {
    private final JdbcTemplate jdbcTemplate;

    public CourseCurriculumRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /* ── 章节 ── */

    public List<CourseChapterRecord> listChapters(UUID courseId) {
        return jdbcTemplate.query("""
                SELECT ch.id, ch.course_id, ch.parent_id, ch.title, ch.description,
                       ch.sort_order, ch.status,
                       (SELECT COUNT(*)
                          FROM edu_course_resource r
                         WHERE r.chapter_id = ch.id
                           AND r.status = 'ACTIVE'
                           AND r.is_latest = TRUE) AS resource_count
                  FROM edu_course_chapter ch
                 WHERE ch.course_id = ?
                   AND ch.status = 'ACTIVE'
                 ORDER BY ch.sort_order ASC, ch.created_at ASC
                """, this::mapChapter, courseId);
    }

    public Optional<CourseChapterRecord> findChapterById(UUID id) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT ch.id, ch.course_id, ch.parent_id, ch.title, ch.description,
                           ch.sort_order, ch.status,
                           (SELECT COUNT(*)
                              FROM edu_course_resource r
                             WHERE r.chapter_id = ch.id
                               AND r.status = 'ACTIVE'
                               AND r.is_latest = TRUE) AS resource_count,
                           (SELECT COUNT(*)
                              FROM edu_course_chapter child
                             WHERE child.parent_id = ch.id
                               AND child.status = 'ACTIVE') AS child_count
                      FROM edu_course_chapter ch
                     WHERE ch.id = ?
                    """, (rs, rowNum) -> new CourseChapterRecord(
                    rs.getObject("id", UUID.class),
                    rs.getObject("course_id", UUID.class),
                    rs.getObject("parent_id", UUID.class),
                    rs.getString("title"),
                    rs.getString("description"),
                    rs.getInt("sort_order"),
                    rs.getString("status"),
                    rs.getLong("resource_count"),
                    rs.getLong("child_count")
            ), id));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public CourseChapterRecord createChapter(UUID courseId, CourseChapterUpsertRequest request) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO edu_course_chapter (id, course_id, parent_id, title, description, sort_order)
                VALUES (?, ?, ?, ?, ?, ?)
                """, id, courseId, request.parentId(), request.title().trim(),
                blankToNull(request.description()), normalizeSortOrder(request.sortOrder()));
        return findChapterById(id).orElseThrow();
    }

    public Optional<CourseChapterRecord> updateChapter(UUID id, CourseChapterUpsertRequest request) {
        int updated = jdbcTemplate.update("""
                UPDATE edu_course_chapter
                   SET parent_id = ?,
                       title = ?,
                       description = ?,
                       sort_order = ?,
                       updated_at = NOW()
                 WHERE id = ?
                """, request.parentId(), request.title().trim(),
                blankToNull(request.description()), normalizeSortOrder(request.sortOrder()), id);
        return updated > 0 ? findChapterById(id) : Optional.empty();
    }

    public Optional<CourseChapterRecord> updateChapterStatus(UUID id, String status) {
        int updated = jdbcTemplate.update("""
                UPDATE edu_course_chapter
                   SET status = ?,
                       updated_at = NOW()
                 WHERE id = ?
                """, status, id);
        return updated > 0 ? findChapterById(id) : Optional.empty();
    }

    public boolean hasActiveChildChapters(UUID id) {
        Boolean exists = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                      FROM edu_course_chapter
                     WHERE parent_id = ?
                       AND status = 'ACTIVE'
                )
                """, Boolean.class, id);
        return Boolean.TRUE.equals(exists);
    }

    /* ── 资源 ── */

    public List<CourseResourceRecord> listResources(
            UUID chapterId, String query, String type, int limit, int offset) {
        ArrayList<Object> args = new ArrayList<>();
        List<String> clauses = new ArrayList<>();
        clauses.add("r.chapter_id = ?");
        args.add(chapterId);
        if (query != null && !query.isBlank()) {
            String pattern = "%" + query.trim().toLowerCase() + "%";
            clauses.add("(lower(r.title) LIKE ? OR lower(COALESCE(r.file_name, '')) LIKE ?)");
            args.add(pattern);
            args.add(pattern);
        }
        if (type != null && !type.isBlank()) {
            clauses.add("r.type = ?");
            args.add(type.trim());
        }
        args.add(limit);
        args.add(offset);
        return jdbcTemplate.query("""
                SELECT r.id, r.group_id, r.course_id, r.chapter_id, r.title, r.type,
                       r.file_name, r.mime_type, r.size_bytes, r.url, r.version, r.is_latest,
                       r.status, r.created_by, r.created_at
                  FROM edu_course_resource r
                 WHERE """ + String.join(" AND ", clauses) + """
                 ORDER BY r.created_at DESC
                 LIMIT ? OFFSET ?
                """, this::mapResource, args.toArray());
    }

    public long countResources(UUID chapterId, String query, String type) {
        ArrayList<Object> args = new ArrayList<>();
        List<String> clauses = new ArrayList<>();
        clauses.add("r.chapter_id = ?");
        args.add(chapterId);
        if (query != null && !query.isBlank()) {
            String pattern = "%" + query.trim().toLowerCase() + "%";
            clauses.add("(lower(r.title) LIKE ? OR lower(COALESCE(r.file_name, '')) LIKE ?)");
            args.add(pattern);
            args.add(pattern);
        }
        if (type != null && !type.isBlank()) {
            clauses.add("r.type = ?");
            args.add(type.trim());
        }
        Long total = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                  FROM edu_course_resource r
                 WHERE """ + String.join(" AND ", clauses), Long.class, args.toArray());
        return total == null ? 0 : total;
    }

    public Optional<CourseResourceRecord> findResourceById(UUID id) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT r.id, r.group_id, r.course_id, r.chapter_id, r.title, r.type,
                           r.file_name, r.mime_type, r.size_bytes, r.url, r.version, r.is_latest,
                           r.status, r.created_by, r.created_at
                      FROM edu_course_resource r
                     WHERE r.id = ?
                    """, this::mapResource, id));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public CourseResourceRecord createResource(
            UUID chapterId, UUID courseId, CourseResourceUpsertRequest request, UUID createdBy) {
        UUID id = UUID.randomUUID();
        UUID groupId = request.groupId();
        int version = 1;
        if (groupId != null) {
            Integer maxVersion = jdbcTemplate.queryForObject("""
                    SELECT MAX(version)
                      FROM edu_course_resource
                     WHERE group_id = ?
                    """, Integer.class, groupId);
            if (maxVersion != null) {
                version = maxVersion + 1;
                jdbcTemplate.update("""
                        UPDATE edu_course_resource
                           SET is_latest = FALSE
                         WHERE group_id = ?
                           AND is_latest = TRUE
                        """, groupId);
            }
        } else {
            groupId = UUID.randomUUID();
        }
        jdbcTemplate.update("""
                INSERT INTO edu_course_resource (
                    id, group_id, course_id, chapter_id, title, type, file_name, mime_type,
                    size_bytes, url, version, is_latest, created_by
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, TRUE, ?)
                """, id, groupId, courseId, chapterId, request.title().trim(),
                normalizeType(request.type()), blankToNull(request.fileName()),
                blankToNull(request.mimeType()), normalizeSize(request.sizeBytes()),
                blankToNull(request.url()), version, createdBy);
        return findResourceById(id).orElseThrow();
    }

    public Optional<CourseResourceRecord> updateResourceStatus(UUID id, String status) {
        int updated = jdbcTemplate.update("""
                UPDATE edu_course_resource
                   SET status = ?,
                       updated_at = NOW()
                 WHERE id = ?
                """, status, id);
        return updated > 0 ? findResourceById(id) : Optional.empty();
    }

    /* ── 学生授权 ── */

    public boolean studentAuthorizedForCourse(UUID studentId, UUID courseId) {
        Boolean exists = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                      FROM edu_course_class cc
                      JOIN edu_class cl ON cl.id = cc.class_id AND cl.status = 'ACTIVE'
                      JOIN edu_class_student st ON st.class_id = cl.id
                    WHERE cc.course_id = ?
                      AND cc.status = 'ACTIVE'
                      AND st.student_id = ?
                      AND st.status = 'ACTIVE'
                )
                """, Boolean.class, courseId, studentId);
        return Boolean.TRUE.equals(exists);
    }

    private CourseChapterRecord mapChapter(ResultSet rs, int rowNum) throws SQLException {
        return new CourseChapterRecord(
                rs.getObject("id", UUID.class),
                rs.getObject("course_id", UUID.class),
                rs.getObject("parent_id", UUID.class),
                rs.getString("title"),
                rs.getString("description"),
                rs.getInt("sort_order"),
                rs.getString("status"),
                rs.getLong("resource_count"),
                0
        );
    }

    private CourseResourceRecord mapResource(ResultSet rs, int rowNum) throws SQLException {
        return new CourseResourceRecord(
                rs.getObject("id", UUID.class),
                rs.getObject("group_id", UUID.class),
                rs.getObject("course_id", UUID.class),
                rs.getObject("chapter_id", UUID.class),
                rs.getString("title"),
                rs.getString("type"),
                rs.getString("file_name"),
                rs.getString("mime_type"),
                rs.getLong("size_bytes"),
                rs.getString("url"),
                rs.getInt("version"),
                rs.getBoolean("is_latest"),
                rs.getString("status"),
                rs.getObject("created_by", UUID.class),
                rs.getObject("created_at", java.time.OffsetDateTime.class)
        );
    }

    private static String normalizeType(String value) {
        if (value == null || value.isBlank()) {
            return "DOC";
        }
        return value.trim();
    }

    private static long normalizeSize(Long value) {
        return value == null || value < 0 ? 0 : value;
    }

    private static int normalizeSortOrder(Integer value) {
        return value == null ? 0 : value;
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}