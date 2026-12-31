package cn.sec.hn.lqedu.scheduler.job;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * sched.job / job_event / job_outbox 的持久化 [TD-6.5]。
 *
 * <p>数据库队列使用 FOR UPDATE SKIP LOCKED，支持多调度器副本并行领取。
 */
@Repository
public class JobRepository {

    private static final String SELECT_JOB = """
            SELECT id, status, job_type, user_id, lab_id, image_id, priority, interruptible,
                   cpu_cores, memory_mb, gpu_count, deadline, attempt, checkpoint_uri,
                   lease_owner, lease_until, last_error, node_id, pool_id,
                   instance_id, workspace_url, traceparent,
                   created_at, updated_at, queued_at,
                   placed_at, started_at, finished_at, version
            FROM sched.job
            """;

    private final JdbcTemplate jdbc;
    private final RowMapper<SchedJob> mapper = this::mapJob;

    public JobRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(SchedJob job) {
        jdbc.update("""
                INSERT INTO sched.job(
                    id, status, job_type, user_id, lab_id, image_id, priority, interruptible,
                    cpu_cores, memory_mb, gpu_count, deadline, attempt, checkpoint_uri,
                    node_id, pool_id, instance_id, workspace_url, traceparent, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, job.id(), job.status().name(), job.jobType(), job.userId(), job.labId(),
                job.imageId(), job.priority(), job.interruptible(), job.cpuCores(),
                job.memoryMb(), job.gpuCount(), timestamp(job.deadline()), job.attempt(),
                job.checkpointUri(), job.nodeId(), job.poolId(), job.instanceId(), job.workspaceUrl(),
                job.traceparent(), timestamp(job.createdAt()), timestamp(job.updatedAt()), job.version());
    }

    public Optional<SchedJob> findById(UUID id) {
        return jdbc.query(SELECT_JOB + " WHERE id = ?", mapper, id).stream().findFirst();
    }

    public Optional<SchedJob> findByIdForUpdate(UUID id) {
        return jdbc.query(SELECT_JOB + " WHERE id = ? FOR UPDATE", mapper, id)
                .stream().findFirst();
    }

    public Optional<SchedJob> findNextQueuedForUpdate() {
        return jdbc.query(SELECT_JOB + """
                 WHERE status = 'QUEUED'
                 ORDER BY priority DESC, queued_at ASC, created_at ASC
                 LIMIT 1 FOR UPDATE SKIP LOCKED
                """, mapper).stream().findFirst();
    }

    public List<SchedJob> list(String status, int limit) {
        if (status == null) {
            return jdbc.query(SELECT_JOB + " ORDER BY created_at DESC LIMIT ?", mapper, limit);
        }
        return jdbc.query(SELECT_JOB
                + " WHERE status = ? ORDER BY created_at DESC LIMIT ?", mapper, status, limit);
    }

    public List<SchedJob> findExpiredLeasesForUpdate(Instant now) {
        return jdbc.query(SELECT_JOB + """
                 WHERE status IN ('PLACED', 'PROVISIONING')
                   AND lease_until IS NOT NULL
                   AND lease_until < ?
                 ORDER BY lease_until
                 LIMIT 20 FOR UPDATE SKIP LOCKED
                """, mapper, timestamp(now));
    }

    /**
     * 更新状态并做状态守卫；返回 0 表示状态已被其他线程改变。
     */
    public int updateStatus(SchedJob current, JobStatus target, Instant now,
                            String leaseOwner, Instant leaseUntil, int attempt,
                            String lastError) {
        boolean clearLease = target.terminal() || target == JobStatus.QUEUED;
        boolean clearPlacement = target == JobStatus.QUEUED;
        Instant queuedAt = target == JobStatus.QUEUED ? now : current.queuedAt();
        Instant placedAt = target == JobStatus.PLACED ? now : current.placedAt();
        Instant startedAt = target == JobStatus.RUNNING ? now : current.startedAt();
        Instant finishedAt = target.terminal() ? now : current.finishedAt();
        String effectiveError = target == JobStatus.FAILED ? lastError : current.lastError();
        return jdbc.update("""
                UPDATE sched.job
                   SET status = ?, lease_owner = ?, lease_until = ?, attempt = ?,
                       last_error = ?, node_id = ?, pool_id = ?,
                       queued_at = ?, placed_at = ?, started_at = ?,
                       finished_at = ?, updated_at = ?, version = version + 1
                 WHERE id = ? AND status = ?
                """, target.name(), clearLease ? null : leaseOwner,
                timestamp(clearLease ? null : leaseUntil), attempt, effectiveError,
                clearPlacement ? null : current.nodeId(),
                clearPlacement ? null : current.poolId(),
                timestamp(queuedAt), timestamp(placedAt), timestamp(startedAt),
                timestamp(finishedAt), timestamp(now), current.id(), current.status().name());
    }

    /**
     * 更新状态并回写运行实例与工作区代理地址（Provisioner 回调专用）。
     */
    public int updateRuntimeStatus(SchedJob current, JobStatus target, Instant now,
                                   String instanceId, String workspaceUrl, String lastError) {
        boolean clearLease = target.terminal() || target == JobStatus.QUEUED;
        boolean clearPlacement = target == JobStatus.QUEUED;
        Instant startedAt = target == JobStatus.RUNNING ? now : current.startedAt();
        Instant finishedAt = target.terminal() ? now : current.finishedAt();
        String effectiveError = target == JobStatus.FAILED ? lastError : current.lastError();
        String effectiveInstance = (instanceId == null || instanceId.isBlank())
                ? current.instanceId() : instanceId.trim();
        String effectiveUrl = (workspaceUrl == null || workspaceUrl.isBlank())
                ? current.workspaceUrl() : workspaceUrl.trim();
        return jdbc.update("""
                UPDATE sched.job
                   SET status = ?, lease_owner = ?, lease_until = ?,
                       last_error = ?, node_id = ?, pool_id = ?,
                       instance_id = ?, workspace_url = ?,
                       started_at = ?, finished_at = ?, updated_at = ?, version = version + 1
                 WHERE id = ? AND status = ?
                """, target.name(), clearLease ? null : current.leaseOwner(),
                timestamp(clearLease ? null : current.leaseUntil()), effectiveError,
                clearPlacement ? null : current.nodeId(),
                clearPlacement ? null : current.poolId(),
                effectiveInstance, effectiveUrl,
                timestamp(startedAt), timestamp(finishedAt), timestamp(now),
                current.id(), current.status().name());
    }

    /**
     * 放置成功：QUEUED -> PLACED，同时写入节点与租约。
     */
    public int place(SchedJob current, String nodeId, String poolId, Instant now,
                     String leaseOwner, Instant leaseUntil, int attempt) {
        return jdbc.update("""
                UPDATE sched.job
                   SET status = 'PLACED', node_id = ?, pool_id = ?,
                       lease_owner = ?, lease_until = ?, attempt = ?,
                       placed_at = ?, updated_at = ?, version = version + 1
                 WHERE id = ? AND status = 'QUEUED'
                """, nodeId, poolId, leaseOwner, timestamp(leaseUntil), attempt,
                timestamp(now), timestamp(now), current.id());
    }

    public void recordEvent(UUID jobId, JobStatus from, JobStatus to, String actor,
                            String reason, Instant createdAt) {
        jdbc.update("""
                INSERT INTO sched.job_event(job_id, from_status, to_status, actor, reason, created_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, jobId, from == null ? null : from.name(), to.name(), actor, reason,
                timestamp(createdAt));
    }

    public void appendOutbox(UUID jobId, String eventType, String payload, Instant createdAt) {
        jdbc.update("""
                INSERT INTO sched.job_outbox(job_id, event_type, payload, created_at)
                VALUES (?, ?, ?, ?)
                """, jobId, eventType, payload, timestamp(createdAt));
    }

    public List<JobEvent> listEvents(UUID jobId) {
        return jdbc.query("""
                SELECT id, job_id, from_status, to_status, actor, reason, created_at
                  FROM sched.job_event
                 WHERE job_id = ?
                 ORDER BY id
                """, (rs, rowNum) -> new JobEvent(
                rs.getLong("id"),
                rs.getObject("job_id", UUID.class),
                rs.getString("from_status") == null ? null
                        : JobStatus.valueOf(rs.getString("from_status")),
                JobStatus.valueOf(rs.getString("to_status")),
                rs.getString("actor"),
                rs.getString("reason"),
                instant(rs, "created_at")), jobId);
    }

    public Map<String, Long> countsByStatus() {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (JobStatus status : JobStatus.values()) {
            counts.put(status.name(), 0L);
        }
        jdbc.query("SELECT status, COUNT(*) AS total FROM sched.job GROUP BY status", rs -> {
            counts.put(rs.getString("status"), rs.getLong("total"));
        });
        return counts;
    }

    private SchedJob mapJob(ResultSet rs, int rowNum) throws SQLException {
        return new SchedJob(
                rs.getObject("id", UUID.class),
                JobStatus.valueOf(rs.getString("status")),
                rs.getString("job_type"),
                rs.getObject("user_id", UUID.class),
                rs.getString("lab_id"),
                rs.getString("image_id"),
                rs.getInt("priority"),
                rs.getBoolean("interruptible"),
                rs.getInt("cpu_cores"),
                rs.getInt("memory_mb"),
                rs.getInt("gpu_count"),
                instant(rs, "deadline"),
                rs.getInt("attempt"),
                rs.getString("checkpoint_uri"),
                rs.getString("lease_owner"),
                instant(rs, "lease_until"),
                rs.getString("last_error"),
                rs.getString("node_id"),
                rs.getString("pool_id"),
                rs.getString("instance_id"),
                rs.getString("workspace_url"),
                rs.getString("traceparent"),
                instant(rs, "created_at"),
                instant(rs, "updated_at"),
                instant(rs, "queued_at"),
                instant(rs, "placed_at"),
                instant(rs, "started_at"),
                instant(rs, "finished_at"),
                rs.getLong("version"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }
}
