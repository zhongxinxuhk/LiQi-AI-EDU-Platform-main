package cn.sec.hn.lqedu.scheduler.resource;

import cn.sec.hn.lqedu.scheduler.job.SchedJob;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

/**
 * 节点资源视图 [TD-6.1 / TD-6.6]。
 *
 * <p>持久化最近一次心跳；{@code fresh} 由服务端按 TTL 计算，不落库。
 */
public record NodeResourceView(
        String nodeId,
        String poolId,
        String hostname,
        String provider,
        String status,
        int totalCpuCores,
        int usedCpuCores,
        int totalMemoryMb,
        int usedMemoryMb,
        int totalGpuCount,
        int usedGpuCount,
        String gpuModel,
        List<String> imageIds,
        Instant lastHeartbeatAt,
        Instant updatedAt,
        long version,
        boolean fresh) {

    public NodeResourceView {
        imageIds = imageIds == null ? List.of() : List.copyOf(imageIds);
    }

    @JsonProperty("freeCpuCores")
    public int freeCpuCores() {
        return totalCpuCores - usedCpuCores;
    }

    @JsonProperty("freeMemoryMb")
    public int freeMemoryMb() {
        return totalMemoryMb - usedMemoryMb;
    }

    @JsonProperty("freeGpuCount")
    public int freeGpuCount() {
        return totalGpuCount - usedGpuCount;
    }

    public boolean hasCapacity(SchedJob job) {
        return freeCpuCores() >= job.cpuCores()
                && freeMemoryMb() >= job.memoryMb()
                && freeGpuCount() >= job.gpuCount();
    }

    public boolean hasImage(String imageId) {
        return imageIds.contains(imageId);
    }

    public NodeResourceView withFresh(boolean fresh) {
        return new NodeResourceView(nodeId, poolId, hostname, provider, status,
                totalCpuCores, usedCpuCores, totalMemoryMb, usedMemoryMb,
                totalGpuCount, usedGpuCount, gpuModel, imageIds,
                lastHeartbeatAt, updatedAt, version, fresh);
    }
}
