package cn.sec.hn.lqedu.provisioner.bridge;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.common.tracing.OtlpSpanExporter;
import cn.sec.hn.lqedu.common.tracing.TraceContext;
import cn.sec.hn.lqedu.provider.ComputeProvider;
import cn.sec.hn.lqedu.provider.Endpoint;
import cn.sec.hn.lqedu.provider.InstanceRef;
import cn.sec.hn.lqedu.provider.LaunchResult;
import cn.sec.hn.lqedu.provider.LaunchSpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 计算面三服务串联编排器：
 * 1) 向 lqedu-scheduler 领取 PLACED 作业；
 * 2) 落库 provisioner.job_attempt 并回调 PROVISIONING；
 * 3) 下发 lqedu-node-agent 或本地 ComputeProvider 拉起容器；
 * 4) 回调 lqedu-scheduler 为 RUNNING 并写入 workspaceUrl；
 * 5) 支持进程崩溃重启后通过 reconcilePendingAttempts() 幂等重放（ACR-27）。
 */
@Service
public class JobProvisioningBridge {

    private static final Logger log = LoggerFactory.getLogger(JobProvisioningBridge.class);

    private final SchedulerBridgeClient scheduler;
    private final NodeAgentBridgeClient nodeAgent;
    private final ComputeProvider computeProvider;
    private final JobAttemptRepository attempts;
    private final OtlpSpanExporter spanExporter;
    private final boolean pollEnabled;
    private final String workerId;
    private final int leaseSeconds;

    @Autowired
    public JobProvisioningBridge(
            SchedulerBridgeClient scheduler,
            NodeAgentBridgeClient nodeAgent,
            ComputeProvider computeProvider,
            JobAttemptRepository attempts,
            ObjectProvider<OtlpSpanExporter> spanExporterProvider,
            @Value("${lqedu.provisioner.scheduler-poll-enabled:false}") boolean pollEnabled,
            @Value("${lqedu.provisioner.worker-id:provisioner-local}") String workerId,
            @Value("${lqedu.provisioner.lease-seconds:120}") int leaseSeconds) {
        this(scheduler, nodeAgent, computeProvider, attempts,
                spanExporterProvider == null ? null : spanExporterProvider.getIfAvailable(),
                pollEnabled, workerId, leaseSeconds);
    }

    public JobProvisioningBridge(
            SchedulerBridgeClient scheduler,
            NodeAgentBridgeClient nodeAgent,
            ComputeProvider computeProvider,
            JobAttemptRepository attempts,
            boolean pollEnabled,
            String workerId,
            int leaseSeconds) {
        this(scheduler, nodeAgent, computeProvider, attempts, (OtlpSpanExporter) null,
                pollEnabled, workerId, leaseSeconds);
    }

    private JobProvisioningBridge(
            SchedulerBridgeClient scheduler,
            NodeAgentBridgeClient nodeAgent,
            ComputeProvider computeProvider,
            JobAttemptRepository attempts,
            OtlpSpanExporter spanExporter,
            boolean pollEnabled,
            String workerId,
            int leaseSeconds) {
        this.scheduler = scheduler;
        this.nodeAgent = nodeAgent;
        this.computeProvider = computeProvider;
        this.attempts = attempts;
        this.spanExporter = spanExporter;
        this.pollEnabled = pollEnabled;
        this.workerId = workerId;
        this.leaseSeconds = leaseSeconds;
    }

    @Scheduled(fixedDelayString = "${lqedu.provisioner.scheduler-poll-interval-ms:3000}",
            initialDelayString = "${lqedu.provisioner.scheduler-poll-initial-delay-ms:5000}")
    public void pollScheduled() {
        if (!pollEnabled) {
            return;
        }
        try {
            reconcilePendingAttempts();
            pollAndProvisionOnce();
        } catch (Exception e) {
            log.warn("调度器轮询供给异常：{}", e.getMessage());
        }
    }

    /**
     * 领取并供给一条调度器作业；无待处理作业返回 empty。
     */
    public Optional<JobAttemptRepository.JobAttempt> pollAndProvisionOnce() {
        Optional<SchedulerBridgeClient.ClaimedJob> claimed = scheduler.claimNext(workerId, leaseSeconds);
        if (claimed.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(provisionClaimedJob(claimed.get()));
    }

    public JobAttemptRepository.JobAttempt provisionClaimedJob(SchedulerBridgeClient.ClaimedJob job) {
        TraceContext ctx = TraceContext.fromIncoming(job.traceparent(), null);
        long startNano = nowUnixNano();
        int statusCode = 200;
        try (TraceContext.Scope ignored = TraceContext.openScope(ctx)) {
            UUID attemptId = attempts.find(job.id())
                    .map(JobAttemptRepository.JobAttempt::attemptId)
                    .orElseGet(UUID::randomUUID);
            JobAttemptRepository.JobAttempt saved = attempts.upsertProvisioning(
                    job.id(),
                    attemptId,
                    Math.max(1, job.attempt()),
                    job.userId(),
                    job.labId(),
                    job.imageId(),
                    Math.max(1, job.cpuCores()),
                    Math.max(512, job.memoryMb()),
                    job.nodeId(),
                    job.poolId());
            scheduler.reportRuntime(job.id(), "PROVISIONING", null, null,
                    "供给器已接单 attemptId=" + attemptId + " node=" + job.nodeId());
            JobAttemptRepository.JobAttempt result = executeAttempt(saved);
            if ("FAILED".equals(result.status())) {
                statusCode = 500;
            }
            return result;
        } finally {
            if (spanExporter != null) {
                long endNano = Math.max(startNano + 1, nowUnixNano());
                Map<String, String> attrs = new LinkedHashMap<>();
                attrs.put("lqedu.job_id", String.valueOf(job.id()));
                attrs.put("lqedu.lab_id", job.labId() == null ? "" : job.labId());
                attrs.put("lqedu.node_id", job.nodeId() == null ? "" : job.nodeId());
                spanExporter.export(new OtlpSpanExporter.SpanRecord(
                        spanExporter.serviceName(),
                        ctx.traceId(),
                        ctx.spanId(),
                        ctx.parentSpanId(),
                        "provisioner.provisionClaimedJob",
                        5, // SPAN_KIND_CONSUMER
                        startNano,
                        endNano,
                        statusCode,
                        attrs));
            }
        }
    }

    private static long nowUnixNano() {
        Instant now = Instant.now();
        return now.getEpochSecond() * 1_000_000_000L + now.getNano();
    }

    /**
     * 崩溃重启恢复（ACR-27）：重放所有滞留在 PROVISIONING 的作业尝试，幂等拉起并回写 RUNNING。
     */
    public List<JobAttemptRepository.JobAttempt> reconcilePendingAttempts() {
        List<JobAttemptRepository.JobAttempt> pending = attempts.findPendingForReplay(20);
        List<JobAttemptRepository.JobAttempt> replayed = new ArrayList<>();
        for (JobAttemptRepository.JobAttempt attempt : pending) {
            replayed.add(executeAttempt(attempt));
        }
        return replayed;
    }

    public void destroyJob(UUID jobId) {
        JobAttemptRepository.JobAttempt attempt = attempts.find(jobId).orElse(null);
        if (attempt == null) {
            return;
        }
        if (nodeAgent.isRemoteAgentEnabled()) {
            nodeAgent.destroy(attempt.attemptId());
        } else {
            computeProvider.destroy(new InstanceRef(
                    computeProvider.type().name(),
                    attempt.instanceId(),
                    attempt.attemptId()));
        }
        attempts.markStopped(jobId);
    }

    public List<JobAttemptRepository.JobAttempt> listAttempts(int limit) {
        return attempts.listRecent(Math.max(1, Math.min(limit, 100)));
    }

    public JobAttemptRepository.JobAttempt getAttempt(UUID jobId) {
        return attempts.find(jobId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "未找到该作业的供给记录：" + jobId));
    }

    private JobAttemptRepository.JobAttempt executeAttempt(JobAttemptRepository.JobAttempt attempt) {
        String basePath = "/api/workspaces/" + attempt.attemptId() + "/proxy/jupyter";
        try {
            String instanceId;
            String workspaceUrl;
            if (nodeAgent.isRemoteAgentEnabled()) {
                NodeAgentBridgeClient.AgentLaunchResult launched = nodeAgent.launch(
                        attempt.attemptId(),
                        attempt.jobId(),
                        attempt.userId(),
                        attempt.labId(),
                        attempt.imageId(),
                        attempt.cpuCores(),
                        attempt.memoryMb(),
                        basePath);
                instanceId = launched.instanceId();
                workspaceUrl = launched.workspaceUrl();
            } else {
                LaunchResult launched = computeProvider.launch(new LaunchSpec(
                        attempt.attemptId(),
                        attempt.jobId(),
                        attempt.userId(),
                        attempt.labId() == null ? "lab-default" : attempt.labId(),
                        attempt.imageId(),
                        basePath));
                Endpoint ep = computeProvider.expose(new InstanceRef(
                        computeProvider.type().name(),
                        launched.instanceId(),
                        attempt.attemptId()));
                instanceId = launched.instanceId();
                workspaceUrl = "http://" + ep.host() + ":" + ep.port() + basePath + "/lab";
            }
            attempts.markRunning(attempt.jobId(), instanceId, workspaceUrl);
            scheduler.reportRuntime(attempt.jobId(), "RUNNING", instanceId, workspaceUrl,
                    "容器已就绪 instance=" + instanceId);
            return attempts.find(attempt.jobId()).orElseThrow();
        } catch (RuntimeException error) {
            String reason = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
            attempts.markFailed(attempt.jobId(), reason);
            try {
                scheduler.reportRuntime(attempt.jobId(), "FAILED", null, null, "供给失败：" + reason);
            } catch (RuntimeException ignored) {
                log.warn("回调调度器失败状态异常：{}", ignored.getMessage());
            }
            return attempts.find(attempt.jobId()).orElseThrow();
        }
    }
}
