package cn.sec.hn.lqedu.application;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

/**
 * 申请持久层（学生本人视角，只读）。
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
