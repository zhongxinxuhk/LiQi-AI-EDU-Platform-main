package cn.sec.hn.lqedu.scheduler.job;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.common.tracing.TraceContext;
import cn.sec.hn.lqedu.scheduler.placement.PlacementChoice;
import cn.sec.hn.lqedu.scheduler.placement.PlacementDecisionView;
import cn.sec.hn.lqedu.scheduler.placement.PlacementService;
import cn.sec.hn.lqedu.scheduler.quota.TenantQuotaService;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 作业受理、DB 队列与状态迁移 [TD-6.5]。
 *
 * <p>提交返回时只保证已落库并进入 QUEUED；真正的放置/供给由后续调度循环和
 * provisioner 接续，HTTP 请求不等待容器启动。
 */
@Service
public class JobQueueService {

    private static final Logger log = LoggerFactory.getLogger(JobQueueService.class);
    private static final int DEFAULT_LIST_LIMIT = 50;
    private static final int MAX_LIST_LIMIT = 200;
    private static final int MIN_LEASE_SECONDS = 10;
    private static final int MAX_LEASE_SECONDS = 3600;

    private final JobRepository jobs;
    private final PlacementService placement;
    private final ObjectMapper objectMapper;
    private final int defaultLeaseSeconds;
    private final TenantQuotaService tenantQuotaService;

    public JobQueueService(JobRepository jobs, PlacementService placement,
                           ObjectMapper objectMapper,
                           int defaultLeaseSeconds) {
        this(jobs, placement, objectMapper, defaultLeaseSeconds, null);
    }

    @Autowired
    public JobQueueService(JobRepository jobs, PlacementService placement,
                           ObjectMapper objectMapper,
                           @Value("${lqedu.scheduler.lease-seconds:60}") int defaultLeaseSeconds,
                           TenantQuotaService tenantQuotaService) {
        this.jobs = jobs;
        this.placement = placement;
        this.objectMapper = objectMapper;
        this.defaultLeaseSeconds = defaultLeaseSeconds;
        this.tenantQuotaService = tenantQuotaService;
    }

    @Transactional
    public SchedJob submit(JobSubmitRequest request) {
        return submit(request, null);
    }

    @Transactional
    public SchedJob submit(JobSubmitRequest request, UUID organizationId) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "作业请求不能为空。");
        }
        UUID userId = request.userId();
        if (userId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "用户编号不能为空。");
        }
        String jobType = requireText(request.jobType(), "作业类型不能为空。", 64)
                .toUpperCase(Locale.ROOT);
        String imageId = requireText(request.imageId(), "镜像编号不能为空。", 200);
        String labId = optionalText(request.labId(), "实验编号", 160);
        int priority = bounded(request.priority(), 50, 0, 100, "优先级");
        int cpuCores = bounded(request.cpuCores(), 1, 1, 1024, "CPU 核数");
        int memoryMb = bounded(request.memoryMb(), 1024, 1, 4_194_304, "内存");
        int gpuCount = bounded(request.gpuCount(), 0, 0, 64, "GPU 数量");
        Instant now = Instant.now();
        if (request.deadline() != null && !request.deadline().isAfter(now)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "截止时间必须晚于当前时间。");
        }
        if (tenantQuotaService != null && organizationId != null) {
            tenantQuotaService.enforceBeforeSubmit(organizationId, cpuCores, gpuCount);
        }

        UUID id = UUID.randomUUID();
        SchedJob submitted = new SchedJob(
                id, JobStatus.SUBMITTED, jobType, userId, labId, imageId, priority,
                Boolean.TRUE.equals(request.interruptible()), cpuCores, memoryMb, gpuCount,
                request.deadline(), 0, null, null, null, null, null, null, null, null,
                TraceContext.currentTraceparent(),
                now, now, null, null, null, null, 0);
        jobs.insert(submitted);
        if (tenantQuotaService != null && organizationId != null) {
            tenantQuotaService.bindJobOrganization(id, organizationId);
        }
        jobs.recordEvent(id, null, JobStatus.SUBMITTED, "user:" + userId, "提交作业", now);
        jobs.appendOutbox(id, "job.submitted", submittedPayload(submitted), now);

        int queued = jobs.updateStatus(submitted, JobStatus.QUEUED, now, null, null, 0, null);
        if (queued != 1) {
            throw new ApiException(HttpStatus.CONFLICT, "作业入队失败，请重试。");
        }
        jobs.recordEvent(id, JobStatus.SUBMITTED, JobStatus.QUEUED, "scheduler", "进入队列", now);
        return get(id);
    }

    public SchedJob get(UUID id) {
        return jobs.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "作业不存在。"));
    }

    public List<SchedJob> list(String status, Integer limit) {
        JobStatus parsed = status == null || status.isBlank() ? null : JobStatus.parse(status);
        int size = limit == null ? DEFAULT_LIST_LIMIT : limit;
        if (size < 1 || size > MAX_LIST_LIMIT) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "limit 必须在 1 到 " + MAX_LIST_LIMIT + " 之间。");
        }
        return jobs.list(parsed == null ? null : parsed.name(), size);
    }

    @Transactional
    public SchedJob transition(UUID id, JobTransitionRequest request) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "状态迁移请求不能为空。");
        }
        JobStatus target = JobStatus.parse(request.targetStatus());
        return transition(id, target, request.reason(), "api");
    }

    @Transactional
    public SchedJob reportRuntime(UUID id, JobRuntimeReportRequest request) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "运行态回调请求不能为空。");
        }
        JobStatus target = JobStatus.parse(request.status());
        SchedJob current = jobs.findByIdForUpdate(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "作业不存在。"));
        // 幂等处理：若目标状态已与当前一致且实例/地址相同，直接返回
        if (current.status() == target) {
            return current;
        }
        JobStateMachine.requireTransition(current.status(), target);
        Instant now = Instant.now();
        String normalizedReason = optionalText(request.reason(), "回调说明", 500);
        String actor = (request.actor() == null || request.actor().isBlank())
                ? "provisioner" : request.actor().trim();
        int updated = jobs.updateRuntimeStatus(
                current, target, now, request.instanceId(), request.workspaceUrl(), normalizedReason);
        if (updated != 1) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "非法状态迁移：" + current.status() + " → " + target + "（SYS-1009）");
        }
        jobs.recordEvent(current.id(), current.status(), target, actor,
                normalizedReason == null ? "运行态回写" : normalizedReason, now);
        return get(id);
    }

    @Transactional
    public SchedJob cancel(UUID id, JobCancelRequest request) {
        String reason = request == null || request.reason() == null || request.reason().isBlank()
                ? "取消作业" : request.reason();
        return transition(id, JobStatus.CANCELED, reason, "api");
    }

    /**
     * 领取一条 QUEUED 作业，写入租约并转为 PLACED。无作业时返回 empty。
     */
    @Transactional
    public Optional<SchedJob> claim(JobClaimRequest request) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "领取请求不能为空。");
        }
        String workerId = requireText(request.workerId(), "workerId 不能为空。", 160);
        int leaseSeconds = bounded(request.leaseSeconds(), defaultLeaseSeconds,
                MIN_LEASE_SECONDS, MAX_LEASE_SECONDS, "租约秒数");
        Optional<SchedJob> candidate = jobs.findNextQueuedForUpdate();
        if (candidate.isEmpty()) {
            return Optional.empty();
        }
        SchedJob current = candidate.get();
        Instant now = Instant.now();
        Instant leaseUntil = now.plusSeconds(leaseSeconds);
        PlacementChoice placementChoice = placement.place(current, now);
        int updated = jobs.place(current, placementChoice.nodeId(), placementChoice.poolId(),
                now, workerId, leaseUntil, current.attempt() + 1);
        if (updated != 1) {
            throw new ApiException(HttpStatus.CONFLICT, "作业已被其他调度器领取，请重试。");
        }
        jobs.recordEvent(current.id(), JobStatus.QUEUED, JobStatus.PLACED, workerId,
                "队列领取，节点 " + placementChoice.nodeId() + "，租约 " + leaseSeconds + " 秒", now);
        return Optional.of(get(current.id()));
    }

    public List<JobEvent> events(UUID id) {
        get(id);
        return jobs.listEvents(id);
    }

    public PlacementDecisionView placement(UUID id) {
        get(id);
        return placement.latest(id);
    }

    public Map<String, Object> stats() {
        Map<String, Long> counts = jobs.countsByStatus();
        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", total);
        result.put("queue_depth", counts.get(JobStatus.QUEUED.name()));
        result.put("statuses", counts);
        return result;
    }

    @Transactional
    public int recoverExpiredLeases() {
        return recoverExpired(Instant.now());
    }

    @Scheduled(fixedDelayString = "${lqedu.scheduler.lease-recovery-ms:30000}",
            initialDelayString = "${lqedu.scheduler.lease-initial-delay-ms:15000}")
    @Transactional
    public void recoverExpiredLeasesScheduled() {
        int recovered = recoverExpired(Instant.now());
        if (recovered > 0) {
            log.warn("回收 {} 条租约过期的调度作业", recovered);
        }
    }

    private int recoverExpired(Instant now) {
        List<SchedJob> expired = jobs.findExpiredLeasesForUpdate(now);
        int recovered = 0;
        for (SchedJob job : expired) {
            int updated = jobs.updateStatus(job, JobStatus.QUEUED, now, null, null,
                    job.attempt(), "租约过期自动回队");
            if (updated == 1) {
                jobs.recordEvent(job.id(), job.status(), JobStatus.QUEUED, "scheduler",
                        "租约过期自动回队", now);
                recovered++;
            }
        }
        return recovered;
    }

    private SchedJob transition(UUID id, JobStatus target, String reason, String actor) {
        SchedJob current = jobs.findByIdForUpdate(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "作业不存在。"));
        JobStateMachine.requireTransition(current.status(), target);
        Instant now = Instant.now();
        String normalizedReason = optionalText(reason, "迁移原因", 500);
        int updated = jobs.updateStatus(current, target, now, current.leaseOwner(),
                current.leaseUntil(), current.attempt(), normalizedReason);
        if (updated != 1) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "非法状态迁移：" + current.status() + " → " + target + "（SYS-1009）");
        }
        jobs.recordEvent(current.id(), current.status(), target, actor,
                normalizedReason == null ? "状态迁移" : normalizedReason, now);
        return get(id);
    }

    private String submittedPayload(SchedJob job) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("jobId", job.id().toString());
        payload.put("jobType", job.jobType());
        payload.put("userId", job.userId().toString());
        payload.put("priority", job.priority());
        payload.put("status", JobStatus.QUEUED.name());
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JacksonException error) {
            throw new IllegalStateException("无法序列化 job.submitted", error);
        }
    }

    private static int bounded(Integer value, int defaultValue, int min, int max, String name) {
        int actual = value == null ? defaultValue : value;
        if (actual < min || actual > max) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    name + "必须在 " + min + " 到 " + max + " 之间。");
        }
        return actual;
    }

    private static String requireText(String value, String message, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message.replace("不能为空", "过长"));
        }
        return trimmed;
    }

    private static String optionalText(String value, String name, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new ApiException(HttpStatus.BAD_REQUEST, name + "不能超过 " + maxLength + " 字符。");
        }
        return trimmed;
    }
}
