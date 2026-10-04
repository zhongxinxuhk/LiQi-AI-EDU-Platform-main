package cn.sec.hn.lqedu.learning;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 学习轨迹事件持久层。
 *
 * <p>本模块只做两件事：<b>写入真实发生的事件</b>、<b>按用户倒序读出</b>。
 * 它不承担任何「补数据」职责 —— 没有事件就不会有记录，页面显示空态，
 * 这正是实施方案 §七.3 要求的「空数据有明确空态，不显示假数据」。
 *
 * <p><b>关于写入失败的处理策略（刻意选择）</b>：{@link #record} 不吞异常。
 * 理由是本仓库的一次「提交作业 / 作业评分」与其轨迹事件属于同一次业务动作，
 * 调用方（{@code AssignmentService#studentSubmit} 已标注 {@code @Transactional}）
 * 会把两者放在同一事务里，要么都成功要么都回滚。相比「尽力而为 + 吞掉异常」，
 * 这种选择没有「主记录已提交但轨迹静默缺失」的不一致窗口，也让缺数据必然暴露。
 */
@Repository
public class LearningEventRepository {

    private final JdbcTemplate jdbcTemplate;

    public LearningEventRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 记录一条学习事件。调用方需保证 {@code userId}、{@code objectId} 非空。
     *
     * <p>时间戳显式用 {@code clock_timestamp()} 而非默认的 {@code NOW()}：
     * 见 {@code V15__learning_event.sql} 注释 —— 批量写入时 {@code NOW()} 会得到
     * 同一事务开始时刻，倒序排列失去稳定次序。
     */
    public void record(UUID userId, LearningEventType type, UUID objectId) {
        jdbcTemplate.update("""
                INSERT INTO edu_learning_event (id, user_id, event_type, object_type, object_id, created_at)
                VALUES (?, ?, ?, ?, ?, clock_timestamp())
                """,
                UUID.randomUUID(), userId, type.name(), type.objectType(), objectId);
    }

    /**
     * 查询某用户最近的学习事件。
     *
     * <p>对象标题在 SQL 里按 {@code object_type} 解析，避免在库中冗余存标题
     * （源数据改名后轨迹不会显示旧名）。当前只有一种对象类型，新增类型时
     * 需在此补一条 LEFT JOIN，见 {@link LearningEventType} 的类注释。
     *
     * <p>排序用 {@code created_at DESC}：{@code record} 已保证时间戳取真实墙钟，
     * 因此批量写入的事件之间也有确定先后。
     */
    public List<LearningEventRecord> listRecent(UUID userId, int limit) {
        return jdbcTemplate.query("""
                SELECT e.id,
                       e.user_id,
                       e.event_type,
                       e.object_type,
                       e.object_id,
                       e.created_at,
                       a.title AS object_title,
                       c.id    AS course_id,
                       c.name  AS course_name
                  FROM edu_learning_event e
             LEFT JOIN edu_assignment a
                    ON e.object_type = 'ASSIGNMENT' AND a.id = e.object_id
             LEFT JOIN edu_course c
                    ON c.id = a.course_id
                 WHERE e.user_id = ?
              ORDER BY e.created_at DESC
                 LIMIT ?
                """, this::mapRecord, userId, limit);
    }

    private LearningEventRecord mapRecord(ResultSet rs, int rowNum) throws SQLException {
        return new LearningEventRecord(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getString("event_type"),
                rs.getString("object_type"),
                rs.getObject("object_id", UUID.class),
                rs.getString("object_title"),
                rs.getObject("course_id", UUID.class),
                rs.getString("course_name"),
                rs.getObject("created_at", OffsetDateTime.class));
    }
}
