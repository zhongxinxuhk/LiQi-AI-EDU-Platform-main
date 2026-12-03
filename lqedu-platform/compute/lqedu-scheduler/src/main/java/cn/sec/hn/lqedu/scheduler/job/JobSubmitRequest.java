package cn.sec.hn.lqedu.scheduler.job;

import java.time.Instant;
import java.util.UUID;

/**
 * 作业提交请求 [TD-6.5]。提交只落库并进入队列，不等待供给。
 */
public record JobSubmitRequest(
        UUID userId,
        String labId,
        String jobType,
        String imageId,
        Integer priority,
        Boolean interruptible,
        Integer cpuCores,
        Integer memoryMb,
        Integer gpuCount,
        Instant deadline) {
}
