package cn.sec.hn.lqedu.resource;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

/**
 * 算力持久层（只读，K8s 缓存 / 预留表）。
 *
 * <p>数据由外部 K8s 接入后同步写入（本期不写入任何行）；查询按节点名定序，
 * 保证接口输出稳定可断言。
 */
@Repository
public class ComputeRepository {

    private final JdbcTemplate jdbcTemplate;

    public ComputeRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 全部算力节点。 */
    public List<ComputeNodeRecord> listNodes() {
        return jdbcTemplate.query("""
                SELECT id, node_name, display_name, status, gpu_count,
                       gpu_usage_percent, mem_usage_percent, running_tasks, updated_at
                  FROM sys_compute_node
                 ORDER BY node_name, id
                """, this::mapRecord);
    }

    private ComputeNodeRecord mapRecord(ResultSet rs, int rowNum) throws SQLException {
        return new ComputeNodeRecord(
                rs.getObject("id", UUID.class),
                rs.getString("node_name"),
                rs.getString("display_name"),
                rs.getString("status"),
                rs.getInt("gpu_count"),
                (Integer) rs.getObject("gpu_usage_percent"),
                (Integer) rs.getObject("mem_usage_percent"),
                rs.getInt("running_tasks"),
                rs.getObject("updated_at", java.time.OffsetDateTime.class));
    }
}