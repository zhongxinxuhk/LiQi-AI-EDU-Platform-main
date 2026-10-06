package cn.sec.hn.lqedu.compliance;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public class ComplianceRepository {
    private final JdbcTemplate jdbcTemplate;

    public ComplianceRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 检查项全量列表（清单规模有限，页面无分页；排序键：sort_order → created_at → id）。 */
    public List<ComplianceItemRecord> list() {
        return jdbcTemplate.query("""
                SELECT id, category, title, description, status, sort_order, created_at, updated_at
                  FROM sys_compliance_item
                 ORDER BY sort_order ASC, created_at ASC, id ASC
                """, this::mapRecord);
    }

    /** 汇总计数：按状态 3 项 + 总项数，一条 SQL 取全书（页面统计卡的数据源）。 */
    public ComplianceSummaryRecord summary() {
        return jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FILTER (WHERE status = 'PASSED')      AS passed,
                       COUNT(*) FILTER (WHERE status = 'PARTIAL')     AS partial,
                       COUNT(*) FILTER (WHERE status = 'IN_PROGRESS') AS in_progress,
                       COUNT(*)                                       AS total
                  FROM sys_compliance_item
                """, (rs, rowNum) -> new ComplianceSummaryRecord(
                rs.getLong("passed"),
                rs.getLong("partial"),
                rs.getLong("in_progress"),
                rs.getLong("total")));
    }

    private ComplianceItemRecord mapRecord(ResultSet rs, int rowNum) throws SQLException {
        return new ComplianceItemRecord(
                rs.getObject("id", UUID.class),
                rs.getString("category"),
                rs.getString("title"),
                rs.getString("description"),
                rs.getString("status"),
                rs.getInt("sort_order"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class));
    }
}
