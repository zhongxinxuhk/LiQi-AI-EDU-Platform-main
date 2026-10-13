package cn.sec.hn.lqedu.application;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 申请持久层。审批通过条件更新竞争同一申请，结论与状态由服务层事务原子提交。
 *
 * <p>申请是学生本人数据：查询恒按 {@code student_id} 过滤，不存在跨学生可见性
 * （对照竞赛的校级全量视图）。排序把「审批中」排最前（学生最关心的状态），
 * 之后按创建时间倒序（新的在前），最后以 id 定序保证稳定。
 */
@Repository
public class ApplicationRepository {

    private final JdbcTemplate jdbcTemplate;

    public ApplicationRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private static final String DETAIL_SELECT = """
            SELECT a.id, a.student_id, COALESCE(u.display_name_zh, u.username) AS student_name,
                   a.title, a.category, a.detail, a.status, a.created_at,
                   r.comment AS review_comment, r.reviewed_at
              FROM edu_application a JOIN app_user u ON u.id = a.student_id
              LEFT JOIN edu_application_review r ON r.application_id = a.id AND r.stage = 1
            """;

    public UUID create(UUID studentId, String title, String category, String detail) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO edu_application (id, student_id, title, category, detail)
                VALUES (?, ?, ?, ?, ?)
                """, id, studentId, title, category, detail);
        return id;
    }

    public Optional<ApplicationDetailResponse> findDetail(UUID id, UUID studentId) {
        // studentId != null 时在 SQL 内做归属过滤，不先暴露他人的申请内容。
        String sql = DETAIL_SELECT + " WHERE a.id = ?" + (studentId == null ? "" : " AND a.student_id = ?");
        Object[] args = studentId == null ? new Object[]{id} : new Object[]{id, studentId};
        return jdbcTemplate.query(sql, this::mapDetail, args).stream().findFirst();
    }

    public List<ApplicationDetailResponse> listForAdmin(String status, int limit, long offset) {
        String where = status == null ? "" : " WHERE a.status = ?";
        Object[] args = status == null ? new Object[]{limit, offset} : new Object[]{status, limit, offset};
        return jdbcTemplate.query(DETAIL_SELECT + where + """
                 ORDER BY CASE a.status WHEN 'PENDING' THEN 0 ELSE 1 END, a.created_at DESC, a.id
                 LIMIT ? OFFSET ?
                """, this::mapDetail, args);
    }

    public long countForAdmin(String status) {
        Long count = status == null
                ? jdbcTemplate.queryForObject("SELECT COUNT(*) FROM edu_application", Long.class)
                : jdbcTemplate.queryForObject("SELECT COUNT(*) FROM edu_application WHERE status = ?", Long.class, status);
        return count == null ? 0 : count;
    }

    /** PostgreSQL 重检竞争更新后的状态，只有一个审批人能够从 PENDING 迁移成功。 */
    public boolean decide(UUID id, String decision) {
        return jdbcTemplate.update("""
                UPDATE edu_application SET status = ?, updated_at = NOW()
                 WHERE id = ? AND status = 'PENDING'
                """, decision, id) == 1;
    }

    public void recordReview(UUID id, UUID reviewerId, String decision, String comment) {
        jdbcTemplate.update("""
                INSERT INTO edu_application_review
                    (id, application_id, stage, reviewer_id, decision, comment, reviewed_at)
                VALUES (?, ?, 1, ?, ?, ?, NOW())
                """, UUID.randomUUID(), id, reviewerId, decision, comment);
    }

    private ApplicationDetailResponse mapDetail(ResultSet rs, int rowNum) throws SQLException {
        return new ApplicationDetailResponse(rs.getObject("id", UUID.class), rs.getObject("student_id", UUID.class),
                rs.getString("student_name"), rs.getString("title"), rs.getString("category"),
                rs.getString("detail"), rs.getString("status"),
                rs.getObject("created_at", java.time.OffsetDateTime.class), rs.getString("review_comment"),
                rs.getObject("reviewed_at", java.time.OffsetDateTime.class));
    }

    /** 查询某学生本人的全部申请。 */
    public List<ApplicationRecord> listForStudent(UUID studentId) {
        return jdbcTemplate.query("""
                SELECT id, title, category, status, created_at
                  FROM edu_application
                 WHERE student_id = ?
                 ORDER BY CASE status
                              WHEN 'PENDING' THEN 0
                              ELSE 1
                          END,
                          created_at DESC,
                          id
                """, this::mapRecord, studentId);
    }

    private ApplicationRecord mapRecord(ResultSet rs, int rowNum) throws SQLException {
        return new ApplicationRecord(
                rs.getObject("id", UUID.class),
                rs.getString("title"),
                ApplicationCategory.valueOf(rs.getString("category")),
                ApplicationStatus.valueOf(rs.getString("status")),
                rs.getObject("created_at", java.time.OffsetDateTime.class));
    }
}
