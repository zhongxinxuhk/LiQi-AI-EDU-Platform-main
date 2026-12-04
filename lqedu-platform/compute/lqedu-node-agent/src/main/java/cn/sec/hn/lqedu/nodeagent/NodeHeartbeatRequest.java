package cn.sec.hn.lqedu.nodeagent;

import java.util.List;

/**
 * 发往调度器的节点心跳载荷。
 */
public record NodeHeartbeatRequest(
        String nodeId,
        String poolId,
        String hostname,
        String provider,
        String status,
        Integer totalCpuCores,
        Integer usedCpuCores,
        Integer totalMemoryMb,
        Integer usedMemoryMb,
        Integer totalGpuCount,
        Integer usedGpuCount,
        String gpuModel,
        List<String> imageIds) {
}
