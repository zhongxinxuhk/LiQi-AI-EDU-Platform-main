package cn.sec.hn.lqedu.notification;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Repository
public class NotificationRepository {
    private final JdbcTemplate jdbcTemplate;

    public NotificationRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void insert(UUID id, UUID recipientId, UUID senderId, String type,
                       String title, String content, String link) {
        jdbcTemplate.update("""
                INSERT INTO edu_notification (id, recipient_id, sender_id, type, title, content, link)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, recipientId, senderId, type, title, content, link);
    }

    public List<NotificationRecord> listByRecipient(UUID recipientId, int limit, int offset) {
        return jdbcTemplate.query("""
                SELECT id, recipient_id, sender_id, type, title, content, link, read_at, created_at
                  FROM edu_notification
                 WHERE recipient_id = ?
                 ORDER BY created_at DESC
                 LIMIT ? OFFSET ?
                """, this::mapNotification, recipientId, limit, offset);
    }

    public long countByRecipient(UUID recipientId) {
        Long total = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                  FROM edu_notification
                 WHERE recipient_id = ?
                """, Long.class, recipientId);
        return total == null ? 0 : total;
    }

    public long countUnread(UUID recipientId) {
        Long total = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                  FROM edu_notification
                 WHERE recipient_id = ?
                   AND read_at IS NULL
                """, Long.class, recipientId);
        return total == null ? 0 : total;
    }

    public Optional<NotificationRecord> findById(UUID id) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT id, recipient_id, sender_id, type, title, content, link, read_at, created_at
                      FROM edu_notification
                     WHERE id = ?
                    """, this::mapNotification, id));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public Optional<NotificationRecord> markRead(UUID id, UUID recipientId) {
        jdbcTemplate.update("""
                UPDATE edu_notification
                   SET read_at = NOW()
                 WHERE id = ?
                   AND recipient_id = ?
                   AND read_at IS NULL
                """, id, recipientId);
        return findById(id);
    }

    public int markAllRead(UUID recipientId) {
        return jdbcTemplate.update("""
                UPDATE edu_notification
                   SET read_at = NOW()
                 WHERE recipient_id = ?
                   AND read_at IS NULL
                """, recipientId);
    }

    /** 展开目标用户：直接用户 + 班级正式成员 + 课程授权班级的正式成员。 */
    public Set<UUID> resolveRecipients(List<UUID> userIds, List<UUID> classIds, List<UUID> courseIds) {
        Set<UUID> recipients = new LinkedHashSet<>();
        if (userIds != null) {
            recipients.addAll(userIds);
        }
        if (classIds != null && !classIds.isEmpty()) {
            for (UUID classId : classIds) {
                recipients.addAll(jdbcTemplate.query("""
                        SELECT student_id
                          FROM edu_class_student
                         WHERE class_id = ?
                           AND status = 'ACTIVE'
                        """, (rs, rowNum) -> rs.getObject("student_id", UUID.class), classId));
            }
        }
        if (courseIds != null && !courseIds.isEmpty()) {
            for (UUID courseId : courseIds) {
                recipients.addAll(jdbcTemplate.query("""
                        SELECT DISTINCT st.student_id
                          FROM edu_course_class cc
                          JOIN edu_class cl ON cl.id = cc.class_id AND cl.status = 'ACTIVE'
                          JOIN edu_class_student st ON st.class_id = cl.id AND st.status = 'ACTIVE'
                         WHERE cc.course_id = ?
                           AND cc.status = 'ACTIVE'
                        """, (rs, rowNum) -> rs.getObject("student_id", UUID.class), courseId));
            }
        }
        return new HashSet<>(recipients);
    }

    private NotificationRecord mapNotification(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        return new NotificationRecord(
                rs.getObject("id", UUID.class),
                rs.getObject("recipient_id", UUID.class),
                rs.getObject("sender_id", UUID.class),
                rs.getString("type"),
                rs.getString("title"),
                rs.getString("content"),
                rs.getString("link"),
                rs.getObject("read_at", java.time.OffsetDateTime.class),
                rs.getObject("created_at", java.time.OffsetDateTime.class)
        );
    }
}