package cn.sec.hn.lqedu.scheduler.resource;

import java.util.List;

/**
 * 节点代理心跳请求 [TD-6.1 / TD-6.6]。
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
