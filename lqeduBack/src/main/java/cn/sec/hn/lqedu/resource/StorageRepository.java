package cn.sec.hn.lqedu.resource;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

/**
 * 存储持久层（只读，MinIO 缓存 / 预留表）。
 *
 * <p>数据由外部 MinIO 接入后同步写入（本期不写入任何行）；查询按桶名定序，
 * 保证接口输出稳定可断言。
 */
@Repository
public class StorageRepository {

    private final JdbcTemplate jdbcTemplate;

    public StorageRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 全部存储桶。 */
    public List<StorageBucketRecord> listBuckets() {
        return jdbcTemplate.query("""
                SELECT id, bucket_name, display_name, total_bytes, used_bytes, object_count, updated_at
                  FROM sys_storage_bucket
                 ORDER BY bucket_name, id
                """, this::mapRecord);
    }

    private StorageBucketRecord mapRecord(ResultSet rs, int rowNum) throws SQLException {
        return new StorageBucketRecord(
                rs.getObject("id", UUID.class),
                rs.getString("bucket_name"),
                rs.getString("display_name"),
                (Long) rs.getObject("total_bytes"),
                (Long) rs.getObject("used_bytes"),
                (Long) rs.getObject("object_count"),
                rs.getObject("updated_at", java.time.OffsetDateTime.class));
    }
}