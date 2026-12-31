package cn.sec.hn.lqedu.scheduler.job;

import java.time.Instant;
import java.util.UUID;

/**
 * 调度作业运行态 [TD-6.1 / TD-6.5]。落 PG sched schema，可对账、可回放。
 */
public record SchedJob(
        UUID id,
        JobStatus status,
        String jobType,
        UUID userId,
        String labId,
        String imageId,
        int priority,
        boolean interruptible,
        int cpuCores,
        int memoryMb,
        int gpuCount,
        Instant deadline,
        int attempt,
        String checkpointUri,
        String leaseOwner,
        Instant leaseUntil,
        String lastError,
        String nodeId,
        String poolId,
        String instanceId,
        String workspaceUrl,
        String traceparent,
        Instant createdAt,
        Instant updatedAt,
        Instant queuedAt,
        Instant placedAt,
        Instant startedAt,
        Instant finishedAt,
        long version) {
}
