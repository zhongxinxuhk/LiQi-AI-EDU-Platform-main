package cn.sec.hn.lqedu.resource;

import java.time.OffsetDateTime;
import java.util.UUID;

/** 单条算力节点响应。{@code status} 为枚举名（ONLINE / OFFLINE），用量未知时为 null。 */
public record ComputeNodeResponse(
        UUID id,
        String nodeName,
        String displayName,
        String status,
        int gpuCount,
        Integer gpuUsagePercent,
        Integer memUsagePercent,
        int runningTasks,
        OffsetDateTime updatedAt
) {
}