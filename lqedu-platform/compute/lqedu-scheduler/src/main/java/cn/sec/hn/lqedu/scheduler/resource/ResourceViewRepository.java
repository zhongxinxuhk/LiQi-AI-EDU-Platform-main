package cn.sec.hn.lqedu.scheduler.resource;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * sched.resource_view 持久化 [TD-6.1]。
 */
@Repository
public class ResourceViewRepository {

    private static final String SELECT_VIEW = """
            SELECT node_id, pool_id, hostname, provider, status,
                   total_cpu_cores, used_cpu_cores, total_memory_mb, used_memory_mb,
                   total_gpu_count, used_gpu_count, gpu_model, image_ids,
                   last_heartbeat_at, updated_at, version
              FROM sched.resource_view
            """;

    private final JdbcTemplate jdbc;
    private final RowMapper<NodeResourceView> mapper = this::mapView;

    public ResourceViewRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<NodeResourceView> findAll() {
        return jdbc.query(SELECT_VIEW + " ORDER BY pool_id, node_id", mapper);
    }

    public Optional<NodeResourceView> findById(String nodeId) {
        return jdbc.query(SELECT_VIEW + " WHERE node_id = ?", mapper, nodeId)
                .stream().findFirst();
    }

    public void upsert(NodeHeartbeatRequest request, Instant now) {
        int updated = update(request, now);
        if (updated > 0) {
            return;
        }
        try {
            insert(request, now);
        } catch (DuplicateKeyException race) {
            // 同一节点并发心跳时另一个事务已插入，改走更新。
            update(request, now);
        }
    }

    private int update(NodeHeartbeatRequest request, Instant now) {
        return jdbc.update("""
                UPDATE sched.resource_view
                   SET pool_id = ?, hostname = ?, provider = ?, status = ?,
                       total_cpu_cores = ?, used_cpu_cores = ?,
                       total_memory_mb = ?, used_memory_mb = ?,
                       total_gpu_count = ?, used_gpu_count = ?, gpu_model = ?,
                       image_ids = ?, last_heartbeat_at = ?, updated_at = ?,
                       version = version + 1
                 WHERE node_id = ?
                """, request.poolId(), request.hostname(), request.provider(), request.status(),
                request.totalCpuCores(), request.usedCpuCores(), request.totalMemoryMb(),
                request.usedMemoryMb(), request.totalGpuCount(), request.usedGpuCount(),
                request.gpuModel(), joinImages(request.imageIds()), timestamp(now),
                timestamp(now), request.nodeId());
    }

    private void insert(NodeHeartbeatRequest request, Instant now) {
        jdbc.update("""
                INSERT INTO sched.resource_view(
                    node_id, pool_id, hostname, provider, status,
                    total_cpu_cores, used_cpu_cores, total_memory_mb, used_memory_mb,
                    total_gpu_count, used_gpu_count, gpu_model, image_ids,
                    last_heartbeat_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0)
                """, request.nodeId(), request.poolId(), request.hostname(), request.provider(),
                request.status(), request.totalCpuCores(), request.usedCpuCores(),
                request.totalMemoryMb(), request.usedMemoryMb(), request.totalGpuCount(),
                request.usedGpuCount(), request.gpuModel(), joinImages(request.imageIds()),
                timestamp(now), timestamp(now));
    }

    private NodeResourceView mapView(ResultSet rs, int rowNum) throws SQLException {
        return new NodeResourceView(
                rs.getString("node_id"),
                rs.getString("pool_id"),
                rs.getString("hostname"),
                rs.getString("provider"),
                rs.getString("status"),
                rs.getInt("total_cpu_cores"),
                rs.getInt("used_cpu_cores"),
                rs.getInt("total_memory_mb"),
                rs.getInt("used_memory_mb"),
                rs.getInt("total_gpu_count"),
                rs.getInt("used_gpu_count"),
                rs.getString("gpu_model"),
                splitImages(rs.getString("image_ids")),
                instant(rs, "last_heartbeat_at"),
                instant(rs, "updated_at"),
                rs.getLong("version"),
                false);
    }

    private static String joinImages(List<String> imageIds) {
        return imageIds == null || imageIds.isEmpty() ? null : String.join(",", imageIds);
    }

    private static List<String> splitImages(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(part -> !part.isEmpty())
                .toList();
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static Timestamp timestamp(Instant value) {
        return Timestamp.from(value);
    }
}
