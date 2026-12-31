package cn.sec.hn.lqedu.provisioner.bridge;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 持久化供给器领取的调度作业尝试，用于故障重启后的幂等重放（ACR-27）。
 */
@Repository
public class JobAttemptRepository {

    public record JobAttempt(
            UUID jobId,
            UUID attemptId,
            int attemptNo,
            UUID userId,
            String labId,
            String imageId,
            int cpuCores,
            int memoryMb,
            String nodeId,
            String poolId,
            String status,
            String instanceId,
            String workspaceUrl,
            String lastError,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {
    }

    private final JdbcTemplate jdbc;

    public JobAttemptRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public JobAttempt upsertProvisioning(UUID jobId, UUID attemptId, int attemptNo, UUID userId,
                                         String labId, String imageId, int cpuCores, int memoryMb,
                                         String nodeId, String poolId) {
        int updated = jdbc.update("""
                UPDATE provisioner.job_attempt
                   SET attempt_no = ?,
                       node_id = ?,
                       pool_id = ?,
                       status = 'PROVISIONING',
                       last_error = NULL,
                       updated_at = CURRENT_TIMESTAMP
                 WHERE job_id = ?
                """, attemptNo, nodeId, poolId, jobId);
        if (updated == 0) {
            jdbc.update("""
                    INSERT INTO provisioner.job_attempt (
                        job_id, attempt_id, attempt_no, user_id, lab_id, image_id,
                        cpu_cores, memory_mb, node_id, pool_id, status
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PROVISIONING')
                    """, jobId, attemptId, attemptNo, userId, labId, imageId,
                    cpuCores, memoryMb, nodeId, poolId);
        }
        return find(jobId).orElseThrow();
    }

    public void markRunning(UUID jobId, String instanceId, String workspaceUrl) {
        jdbc.update("""
                UPDATE provisioner.job_attempt
                   SET status = 'RUNNING',
                       instance_id = ?,
                       workspace_url = ?,
                       last_error = NULL,
                       updated_at = CURRENT_TIMESTAMP
                 WHERE job_id = ?
                """, instanceId, workspaceUrl, jobId);
    }

    public void markFailed(UUID jobId, String error) {
        jdbc.update("""
                UPDATE provisioner.job_attempt
                   SET status = 'FAILED',
                       last_error = ?,
                       updated_at = CURRENT_TIMESTAMP
                 WHERE job_id = ?
                """, error, jobId);
    }

    public void markStopped(UUID jobId) {
        jdbc.update("""
                UPDATE provisioner.job_attempt
                   SET status = 'STOPPED',
                       updated_at = CURRENT_TIMESTAMP
                 WHERE job_id = ?
                """, jobId);
    }

    public Optional<JobAttempt> find(UUID jobId) {
        return jdbc.query("""
                SELECT job_id, attempt_id, attempt_no, user_id, lab_id, image_id,
                       cpu_cores, memory_mb, node_id, pool_id, status, instance_id,
                       workspace_url, last_error, created_at, updated_at
                  FROM provisioner.job_attempt
                 WHERE job_id = ?
                """, this::map, jobId).stream().findFirst();
    }

    public List<JobAttempt> findPendingForReplay(int limit) {
        return jdbc.query("""
                SELECT job_id, attempt_id, attempt_no, user_id, lab_id, image_id,
                       cpu_cores, memory_mb, node_id, pool_id, status, instance_id,
                       workspace_url, last_error, created_at, updated_at
                  FROM provisioner.job_attempt
                 WHERE status = 'PROVISIONING'
                 ORDER BY updated_at ASC
                 LIMIT ?
                """, this::map, limit);
    }

    public List<JobAttempt> listRecent(int limit) {
        return jdbc.query("""
                SELECT job_id, attempt_id, attempt_no, user_id, lab_id, image_id,
                       cpu_cores, memory_mb, node_id, pool_id, status, instance_id,
                       workspace_url, last_error, created_at, updated_at
                  FROM provisioner.job_attempt
                 ORDER BY updated_at DESC
                 LIMIT ?
                """, this::map, limit);
    }

    private JobAttempt map(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        return new JobAttempt(
                rs.getObject("job_id", UUID.class),
                rs.getObject("attempt_id", UUID.class),
                rs.getInt("attempt_no"),
                rs.getObject("user_id", UUID.class),
                rs.getString("lab_id"),
                rs.getString("image_id"),
                rs.getInt("cpu_cores"),
                rs.getInt("memory_mb"),
                rs.getString("node_id"),
                rs.getString("pool_id"),
                rs.getString("status"),
                rs.getString("instance_id"),
                rs.getString("workspace_url"),
                rs.getString("last_error"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class));
    }
}
