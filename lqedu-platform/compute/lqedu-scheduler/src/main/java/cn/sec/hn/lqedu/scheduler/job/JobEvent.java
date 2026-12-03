package cn.sec.hn.lqedu.scheduler.job;

import java.time.Instant;
import java.util.UUID;

/**
 * 作业状态迁移审计 [TD-6.5]。
 */
public record JobEvent(
        long id,
        UUID jobId,
        JobStatus fromStatus,
        JobStatus toStatus,
        String actor,
        String reason,
        Instant createdAt) {
}
