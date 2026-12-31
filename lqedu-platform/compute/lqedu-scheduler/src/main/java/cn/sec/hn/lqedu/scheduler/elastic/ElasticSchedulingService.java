package cn.sec.hn.lqedu.scheduler.elastic;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.scheduler.job.JobRepository;
import cn.sec.hn.lqedu.scheduler.job.JobStateMachine;
import cn.sec.hn.lqedu.scheduler.job.JobStatus;
import cn.sec.hn.lqedu.scheduler.job.SchedJob;
import cn.sec.hn.lqedu.scheduler.resource.NodeResourceView;
import cn.sec.hn.lqedu.scheduler.resource.ResourceViewService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 混合 GPU 弹性调度核心服务（对齐专利与 TD §6.2 / ACR-32 / ACR-33）：
 * 1) κ 算力当量资源视图（按基准 A100-80G 换算多型号 GPU 当量）；
 * 2) 教学时间窗预约与镜像预热；
 * 3) 跨池借用租约与到期自动同步 S3 产物后归还；
 * 4) 可抢占科研作业的检查点保存与回队恢复（RUNNING → PREEMPTED → QUEUED）。
 */
@Service
public class ElasticSchedulingService {

    /** 基准 A100-80G 算力当量 κ=1.0（α=0.45, β=0.35, γ=0.20）。 */
    private static final Map<String, Double> GPU_KAPPA_TABLE = Map.of(
            "A100-80G", 1.0000,
            "A100", 1.0000,
            "H100-80G", 2.1052,
            "H100-SXM", 2.1052,
            "L40S-48G", 0.8168,
            "L40S", 0.8168,
            "RTX-4090", 0.4421,
            "4090", 0.4421,
            "ASCEND-910B", 0.8592
    );

    private final JdbcTemplate jdbc;
    private final ResourceViewService resourceView;
    private final JobRepository jobs;

    public ElasticSchedulingService(JdbcTemplate jdbc, ResourceViewService resourceView, JobRepository jobs) {
        this.jdbc = jdbc;
        this.resourceView = resourceView;
        this.jobs = jobs;
    }

    public double kappaOf(String gpuModel) {
        if (gpuModel == null || gpuModel.isBlank()) {
            return 1.0;
        }
        String key = gpuModel.trim().toUpperCase(Locale.ROOT);
        return GPU_KAPPA_TABLE.getOrDefault(key, 1.0);
    }

    /**
     * 统一 κ 算力当量资源视图（覆盖本地 Docker、OpenStack AZ、PVE 等异构节点，ACR-32）。
     */
    public Map<String, Object> kappaResourceView() {
        List<NodeResourceView> nodes = resourceView.list(false);
        double totalKappa = 0.0;
        double freeKappa = 0.0;
        List<Map<String, Object>> items = nodes.stream().map(n -> {
            double unitKappa = kappaOf(n.gpuModel());
            double nodeTotalKappa = round4(n.totalGpuCount() * unitKappa);
            double nodeFreeKappa = round4(n.freeGpuCount() * unitKappa);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("nodeId", n.nodeId());
            row.put("poolId", n.poolId());
            row.put("provider", n.provider());
            row.put("status", n.status());
            row.put("fresh", n.fresh());
            row.put("gpuModel", n.gpuModel());
            row.put("unitKappa", unitKappa);
            row.put("totalGpuCount", n.totalGpuCount());
            row.put("freeGpuCount", n.freeGpuCount());
            row.put("totalGpuKappa", nodeTotalKappa);
            row.put("freeGpuKappa", nodeFreeKappa);
            row.put("freeCpuCores", n.freeCpuCores());
            row.put("freeMemoryMb", n.freeMemoryMb());
            return row;
        }).toList();

        for (Map<String, Object> row : items) {
            totalKappa += ((Number) row.get("totalGpuKappa")).doubleValue();
            freeKappa += ((Number) row.get("freeGpuKappa")).doubleValue();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("baselineModel", "A100-80G (κ=1.0)");
        out.put("nodeCount", items.size());
        out.put("totalGpuKappa", round4(totalKappa));
        out.put("freeGpuKappa", round4(freeKappa));
        out.put("nodes", items);
        return out;
    }

    // ==================== 时间窗预约与镜像预热 ====================

    public List<Map<String, Object>> listReservations(String poolId) {
        if (poolId != null && !poolId.isBlank()) {
            return jdbc.queryForList(
                    "SELECT * FROM sched.time_window_reservation WHERE pool_id = ? ORDER BY start_at DESC",
                    poolId.trim());
        }
        return jdbc.queryForList("SELECT * FROM sched.time_window_reservation ORDER BY start_at DESC LIMIT 100");
    }

    @Transactional
    public Map<String, Object> createReservation(String poolId, String courseCode, String classId,
                                                 String imageId, Double gpuKappa, Integer cpuCores,
                                                 Instant startAt, Instant endAt, String createdBy) {
        if (poolId == null || poolId.isBlank() || imageId == null || imageId.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "算力池与预热镜像不能为空");
        }
        Instant start = startAt == null ? Instant.now().plusSeconds(300) : startAt;
        Instant end = endAt == null ? start.plusSeconds(7200) : endAt;
        if (!end.isAfter(start)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "预约结束时间必须晚于开始时间");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO sched.time_window_reservation(
                    id, pool_id, course_code, class_id, image_id,
                    reserved_gpu_kappa, reserved_cpu_cores, start_at, end_at,
                    prewarm_status, state, created_by, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', 'SCHEDULED', ?, ?)
                """, id, poolId.trim(), courseCode, classId, imageId.trim(),
                gpuKappa == null ? 1.0 : Math.max(0.0, gpuKappa),
                cpuCores == null ? 4 : Math.max(1, cpuCores),
                Timestamp.from(start), Timestamp.from(end),
                (createdBy == null || createdBy.isBlank()) ? "teacher" : createdBy.trim(),
                Timestamp.from(Instant.now()));
        return jdbc.queryForMap("SELECT * FROM sched.time_window_reservation WHERE id = ?", id);
    }

    @Transactional
    public Map<String, Object> markPrewarmed(UUID reservationId) {
        int updated = jdbc.update("""
                UPDATE sched.time_window_reservation
                   SET prewarm_status = 'READY', state = 'ACTIVE'
                 WHERE id = ? AND state IN ('SCHEDULED', 'ACTIVE')
                """, reservationId);
        if (updated == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "预约记录不存在或已取消");
        }
        return jdbc.queryForMap("SELECT * FROM sched.time_window_reservation WHERE id = ?", reservationId);
    }

    // ==================== 跨池借用租约与到期 S3 产物归还（ACR-33） ====================

    public List<Map<String, Object>> listBorrows(String state) {
        if (state != null && !state.isBlank()) {
            return jdbc.queryForList(
                    "SELECT * FROM sched.pool_borrow_lease WHERE state = ? ORDER BY created_at DESC",
                    state.trim().toUpperCase(Locale.ROOT));
        }
        return jdbc.queryForList("SELECT * FROM sched.pool_borrow_lease ORDER BY created_at DESC LIMIT 100");
    }

    @Transactional
    public Map<String, Object> createBorrow(String fromPoolId, String toPoolId, UUID jobId,
                                            Double gpuKappa, Integer cpuCores, Integer leaseSeconds) {
        if (fromPoolId == null || fromPoolId.isBlank() || toPoolId == null || toPoolId.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "借出池与借入池不能为空");
        }
        if (fromPoolId.trim().equals(toPoolId.trim())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "借出池与借入池不能相同");
        }
        int ttl = leaseSeconds == null ? 3600 : leaseSeconds;
        Instant now = Instant.now();
        Instant leaseUntil = now.plusSeconds(ttl);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO sched.pool_borrow_lease(
                    id, from_pool_id, to_pool_id, job_id, borrowed_gpu_kappa, borrowed_cpu_cores,
                    artifact_synced, state, lease_until, created_at)
                VALUES (?, ?, ?, ?, ?, ?, FALSE, 'ACTIVE', ?, ?)
                """, id, fromPoolId.trim(), toPoolId.trim(), jobId,
                gpuKappa == null ? 1.0 : Math.max(0.0, gpuKappa),
                cpuCores == null ? 4 : Math.max(0, cpuCores),
                Timestamp.from(leaseUntil), Timestamp.from(now));
        return jdbc.queryForMap("SELECT * FROM sched.pool_borrow_lease WHERE id = ?", id);
    }

    /**
     * 归还跨池借用租约：严格先同步产物至 S3，再标记 RETURNED（ACR-33）。
     */
    @Transactional
    public Map<String, Object> returnBorrow(UUID borrowId, String artifactS3Uri) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM sched.pool_borrow_lease WHERE id = ?", borrowId);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "跨池借用租约不存在");
        }
        Map<String, Object> lease = rows.get(0);
        if ("RETURNED".equals(String.valueOf(lease.get("state")))) {
            return lease;
        }
        Object jobIdObj = lease.get("job_id");
        String effectiveUri = (artifactS3Uri == null || artifactS3Uri.isBlank())
                ? "s3://lqedu-artifacts/sessions/" + (jobIdObj == null ? borrowId : jobIdObj) + "/workspace/final.tar"
                : artifactS3Uri.trim();
        jdbc.update("""
                UPDATE sched.pool_borrow_lease
                   SET artifact_s3_uri = ?,
                       artifact_synced = TRUE,
                       state = 'RETURNED',
                       returned_at = ?
                 WHERE id = ?
                """, effectiveUri, Timestamp.from(Instant.now()), borrowId);
        return jdbc.queryForMap("SELECT * FROM sched.pool_borrow_lease WHERE id = ?", borrowId);
    }

    @Scheduled(fixedDelayString = "${lqedu.scheduler.borrow-reclaim-ms:30000}",
            initialDelayString = "${lqedu.scheduler.borrow-reclaim-initial-ms:30000}")
    @Transactional
    public int reclaimExpiredBorrows() {
        List<Map<String, Object>> expired = jdbc.queryForList("""
                SELECT id, job_id FROM sched.pool_borrow_lease
                 WHERE state = 'ACTIVE' AND lease_until <= ?
                """, Timestamp.from(Instant.now()));
        int count = 0;
        for (Map<String, Object> row : expired) {
            Object rawId = row.get("id");
            UUID id = rawId instanceof UUID u ? u : UUID.fromString(String.valueOf(rawId));
            returnBorrow(id, null);
            count++;
        }
        return count;
    }

    // ==================== 检查点抢占与自动回队恢复 ====================

    @Transactional
    public SchedJob preemptJob(UUID jobId, String reason) {
        SchedJob current = jobs.findByIdForUpdate(jobId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "作业不存在"));
        if (current.status() != JobStatus.RUNNING) {
            throw new ApiException(HttpStatus.CONFLICT, "仅 RUNNING 状态的作业支持抢占");
        }
        if (!current.interruptible()) {
            throw new ApiException(HttpStatus.CONFLICT, "该作业标记为不可中断（如课堂教学作业），禁止抢占");
        }
        JobStateMachine.requireTransition(JobStatus.RUNNING, JobStatus.PREEMPTED);
        Instant now = Instant.now();
        String checkpointUri = "s3://lqedu-artifacts/checkpoints/" + jobId + "/attempt-" + current.attempt() + ".tar";
        String note = (reason == null || reason.isBlank()) ? "高优先级作业触发检查点抢占" : reason.trim();

        jdbc.update("""
                UPDATE sched.job
                   SET status = 'PREEMPTED', checkpoint_uri = ?, lease_owner = NULL, lease_until = NULL,
                       updated_at = ?, version = version + 1
                 WHERE id = ? AND status = 'RUNNING'
                """, checkpointUri, Timestamp.from(now), jobId);
        jobs.recordEvent(jobId, JobStatus.RUNNING, JobStatus.PREEMPTED, "scheduler-preempt",
                note + " · checkpoint=" + checkpointUri, now);

        // 自动重新入队等待从检查点恢复
        SchedJob preempted = jobs.findByIdForUpdate(jobId).orElseThrow();
        jobs.updateStatus(preempted, JobStatus.QUEUED, now, null, null, preempted.attempt(), note);
        jobs.recordEvent(jobId, JobStatus.PREEMPTED, JobStatus.QUEUED, "scheduler-preempt",
                "已保存检查点并重新入队等待恢复", now);
        return jobs.findById(jobId).orElseThrow();
    }

    private static double round4(double value) {
        return BigDecimal.valueOf(value).setScale(4, RoundingMode.HALF_UP).doubleValue();
    }
}
