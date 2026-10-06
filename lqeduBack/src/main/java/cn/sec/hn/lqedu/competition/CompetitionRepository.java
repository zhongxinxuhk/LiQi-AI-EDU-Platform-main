package cn.sec.hn.lqedu.competition;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

/**
 * 竞赛持久层（学生视角，只读）。
 *
 * <p>竞赛是校级 / 平台级活动：表无草稿态、无班级维度，全部行对学生可见
 * （对照考试按「课程 ↔ 班级」绑定过滤）。排序把「报名中」排最前，之后
 * 「进行中 / 已结束」；同档内按报名截止升序（无截止的排最后），最后以 id 定序。
 */
@Repository
public class CompetitionRepository {

    private final JdbcTemplate jdbcTemplate;

    public CompetitionRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 查询学生可见的全部竞赛。 */
    public List<CompetitionRecord> listAll() {
        return jdbcTemplate.query("""
                SELECT id, title, description, status, min_team_size, max_team_size, register_deadline
                  FROM edu_competition
                 ORDER BY CASE status
                              WHEN 'REGISTERING' THEN 0
                              WHEN 'ONGOING' THEN 1
                              ELSE 2
                          END,
                          register_deadline ASC NULLS LAST,
                          id
                """, this::mapRecord);
    }

    private CompetitionRecord mapRecord(ResultSet rs, int rowNum) throws SQLException {
        return new CompetitionRecord(
                rs.getObject("id", java.util.UUID.class),
                rs.getString("title"),
                rs.getString("description"),
                CompetitionStatus.valueOf(rs.getString("status")),
                rs.getInt("min_team_size"),
                rs.getInt("max_team_size"),
                rs.getObject("register_deadline", java.time.OffsetDateTime.class));
    }
}
