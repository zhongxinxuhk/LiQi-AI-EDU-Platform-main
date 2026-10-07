package cn.sec.hn.lqedu.resource;

import java.time.OffsetDateTime;
import java.util.UUID;

/** 一条算力节点记录（`sys_compute_node`，K8s 状态缓存 / 预留）。 */
public record ComputeNodeRecord(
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