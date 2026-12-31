package cn.sec.hn.lqedu.scheduler.quota;

import cn.sec.hn.lqedu.common.error.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 机构租户算力配额守卫（并发作业数 / GPU 卡数 / CPU 核数）。
 */
@Service
public class TenantQuotaService {

    public static final int DEFAULT_MAX_JOBS = 50;
    public static final int DEFAULT_MAX_GPU = 8;
    public static final int DEFAULT_MAX_CPU = 128;

    private final JdbcTemplate jdbc;

    public TenantQuotaService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record QuotaPolicy(
            UUID organizationId,
            int maxConcurrentJobs,
            int maxGpuCount,
            int maxCpuCores,
            Instant updatedAt
    ) {
    }

    public record QuotaUsage(
            int activeJobs,
            int activeGpuCount,
            int activeCpuCores
    ) {
    }

    public Optional<QuotaPolicy> findPolicy(UUID organizationId) {
        List<QuotaPolicy> rows = jdbc.query("""
                SELECT organization_id, max_concurrent_jobs, max_gpu_count, max_cpu_cores, updated_at
                  FROM sched.tenant_quota
                 WHERE organization_id = ?
                """, (rs, rowNum) -> {
            Timestamp ts = rs.getTimestamp("updated_at");
            return new QuotaPolicy(
                    rs.getObject("organization_id", UUID.class),
                    rs.getInt("max_concurrent_jobs"),
                    rs.getInt("max_gpu_count"),
                    rs.getInt("max_cpu_cores"),
                    ts == null ? null : ts.toInstant()
            );
        }, organizationId);
        return rows.stream().findFirst();
    }

    public QuotaPolicy upsert(UUID organizationId, int maxConcurrentJobs, int maxGpuCount, int maxCpuCores) {
        if (organizationId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "organizationId 不能为空。");
        }
        if (maxConcurrentJobs < 1 || maxGpuCount < 0 || maxCpuCores < 1) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "配额参数不合法。");
        }
        Instant now = Instant.now();
        int updated = jdbc.update("""
                UPDATE sched.tenant_quota
                   SET max_concurrent_jobs = ?, max_gpu_count = ?, max_cpu_cores = ?, updated_at = ?
                 WHERE organization_id = ?
                """, maxConcurrentJobs, maxGpuCount, maxCpuCores, Timestamp.from(now), organizationId);
        if (updated == 0) {
            jdbc.update("""
                    INSERT INTO sched.tenant_quota(organization_id, max_concurrent_jobs, max_gpu_count, max_cpu_cores, updated_at)
                    VALUES (?, ?, ?, ?, ?)
                    """, organizationId, maxConcurrentJobs, maxGpuCount, maxCpuCores, Timestamp.from(now));
        }
        return new QuotaPolicy(organizationId, maxConcurrentJobs, maxGpuCount, maxCpuCores, now);
    }

    public QuotaUsage currentUsage(UUID organizationId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) AS jobs,
                       COALESCE(SUM(gpu_count), 0) AS gpus,
                       COALESCE(SUM(cpu_cores), 0) AS cpus
                  FROM sched.job
                 WHERE organization_id = ?
                   AND status IN ('SUBMITTED', 'QUEUED', 'PLACED', 'PROVISIONING', 'RUNNING')
                """, (rs, rowNum) -> new QuotaUsage(
                rs.getInt("jobs"),
                rs.getInt("gpus"),
                rs.getInt("cpus")
        ), organizationId);
    }

    public Map<String, Object> summary(UUID organizationId) {
        QuotaPolicy policy = findPolicy(organizationId)
                .orElse(new QuotaPolicy(organizationId, DEFAULT_MAX_JOBS, DEFAULT_MAX_GPU, DEFAULT_MAX_CPU, null));
        QuotaUsage usage = currentUsage(organizationId);
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("organizationId", organizationId);
        resp.put("maxConcurrentJobs", policy.maxConcurrentJobs());
        resp.put("maxGpuCount", policy.maxGpuCount());
        resp.put("maxCpuCores", policy.maxCpuCores());
        resp.put("activeJobs", usage.activeJobs());
        resp.put("activeGpuCount", usage.activeGpuCount());
        resp.put("activeCpuCores", usage.activeCpuCores());
        resp.put("updatedAt", policy.updatedAt());
        return resp;
    }

    public void enforceBeforeSubmit(UUID organizationId, int requestedCpu, int requestedGpu) {
        if (organizationId == null) {
            return;
        }
        Optional<QuotaPolicy> maybe = findPolicy(organizationId);
        if (maybe.isEmpty()) {
            return;
        }
        QuotaPolicy policy = maybe.get();
        QuotaUsage usage = currentUsage(organizationId);
        if (usage.activeJobs() + 1 > policy.maxConcurrentJobs()) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "机构并发作业配额已满（当前 " + usage.activeJobs() + "/" + policy.maxConcurrentJobs() + "）。");
        }
        if (usage.activeGpuCount() + requestedGpu > policy.maxGpuCount()) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "机构 GPU 算力配额不足（已用 " + usage.activeGpuCount() + " + 申请 " + requestedGpu + " > 配额 " + policy.maxGpuCount() + "）。");
        }
        if (usage.activeCpuCores() + requestedCpu > policy.maxCpuCores()) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "机构 CPU 核数配额不足（已用 " + usage.activeCpuCores() + " + 申请 " + requestedCpu + " > 配额 " + policy.maxCpuCores() + "）。");
        }
    }

    public void bindJobOrganization(UUID jobId, UUID organizationId) {
        if (jobId == null || organizationId == null) {
            return;
        }
        jdbc.update("UPDATE sched.job SET organization_id = ? WHERE id = ?", organizationId, jobId);
    }
}
