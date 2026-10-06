package cn.sec.hn.lqedu.course;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public class CourseTemplateRepository {
    private final JdbcTemplate jdbcTemplate;

    public CourseTemplateRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<CourseTemplateRecord> list(int limit, int offset) {
        return jdbcTemplate.query("""
                SELECT t.id, t.name, t.description, t.status,
                       jsonb_array_length(t.chapters) AS chapter_count,
                       COALESCE((
                           SELECT SUM(CASE WHEN jsonb_typeof(chapter->'experiments') = 'number'
                                           THEN (chapter->>'experiments')::int
                                           ELSE 0 END)
                             FROM jsonb_array_elements(t.chapters) AS chapter
                       ), 0) AS experiment_count,
                       t.usage_count, t.created_at, t.updated_at
                  FROM edu_course_template t
                 ORDER BY t.updated_at DESC, t.created_at DESC
                 LIMIT ? OFFSET ?
                """, this::mapRecord, limit, offset);
    }

    public long count() {
        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM edu_course_template", Long.class);
        return total == null ? 0 : total;
    }

    private CourseTemplateRecord mapRecord(ResultSet rs, int rowNum) throws SQLException {
        return new CourseTemplateRecord(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getString("description"),
                rs.getString("status"),
                rs.getLong("chapter_count"),
                rs.getLong("experiment_count"),
                rs.getLong("usage_count"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class));
    }
}
