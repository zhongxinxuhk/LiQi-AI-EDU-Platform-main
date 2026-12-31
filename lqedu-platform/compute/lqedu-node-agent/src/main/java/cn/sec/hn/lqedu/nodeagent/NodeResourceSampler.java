package cn.sec.hn.lqedu.nodeagent;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.lang.management.ManagementFactory;
import java.net.InetAddress;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * 采集本机 CPU/内存与配置的 GPU/镜像信息，形成调度心跳。
 */
@Component
public class NodeResourceSampler {

    private final String nodeId;
    private final String poolId;
    private final String hostname;
    private final String provider;
    private final String status;
    private final int totalGpuCount;
    private final int usedGpuCount;
    private final String gpuModel;
    private final List<String> imageIds;
    private final GpuTelemetryProbe gpuProbe;

    public NodeResourceSampler(
            String nodeId,
            String poolId,
            String provider,
            String status,
            int totalGpuCount,
            int usedGpuCount,
            String gpuModel,
            String imageIds) {
        this(nodeId, poolId, provider, status, totalGpuCount, usedGpuCount, gpuModel, imageIds, null);
    }

    @Autowired
    public NodeResourceSampler(
            @Value("${lqedu.node-agent.node-id:}") String nodeId,
            @Value("${lqedu.node-agent.pool-id:default}") String poolId,
            @Value("${lqedu.node-agent.provider:DOCKER}") String provider,
            @Value("${lqedu.node-agent.status:READY}") String status,
            @Value("${lqedu.node-agent.total-gpu-count:0}") int totalGpuCount,
            @Value("${lqedu.node-agent.used-gpu-count:0}") int usedGpuCount,
            @Value("${lqedu.node-agent.gpu-model:}") String gpuModel,
            @Value("${lqedu.node-agent.image-ids:}") String imageIds,
            GpuTelemetryProbe gpuProbe) {
        this.hostname = hostname();
        this.nodeId = nodeId == null || nodeId.isBlank() ? this.hostname : nodeId.trim();
        this.poolId = poolId;
        this.provider = provider;
        this.status = status;
        this.totalGpuCount = totalGpuCount;
        this.usedGpuCount = usedGpuCount;
        this.gpuModel = gpuModel;
        this.imageIds = parseImages(imageIds);
        this.gpuProbe = gpuProbe;
    }

    public NodeHeartbeatRequest sample() {
        int totalCpu = Math.max(1, Runtime.getRuntime().availableProcessors());
        int totalMemoryMb = 1024;
        int usedMemoryMb = 0;
        int usedCpu = 0;

        java.lang.management.OperatingSystemMXBean base =
                ManagementFactory.getOperatingSystemMXBean();
        if (base instanceof com.sun.management.OperatingSystemMXBean os) {
            long totalBytes = os.getTotalMemorySize();
            long freeBytes = os.getFreeMemorySize();
            if (totalBytes > 0) {
                totalMemoryMb = (int) Math.max(1, totalBytes / (1024 * 1024));
                long usedBytes = Math.max(0, totalBytes - Math.max(0, freeBytes));
                usedMemoryMb = (int) Math.min(totalMemoryMb, usedBytes / (1024 * 1024));
            }
            double cpuLoad = os.getCpuLoad();
            if (cpuLoad >= 0) {
                usedCpu = (int) Math.min(totalCpu, Math.round(cpuLoad * totalCpu));
            }
        }

        Optional<GpuTelemetryProbe.GpuSnapshot> liveGpu = gpuProbe == null ? Optional.empty() : gpuProbe.probe();
        int effectiveTotalGpu = liveGpu.map(GpuTelemetryProbe.GpuSnapshot::totalGpus).orElse(totalGpuCount);
        int effectiveUsedGpu = liveGpu.map(GpuTelemetryProbe.GpuSnapshot::usedGpus).orElse(usedGpuCount);
        String effectiveGpuModel = liveGpu.map(GpuTelemetryProbe.GpuSnapshot::gpuModel).orElse(blankToNull(gpuModel));

        return new NodeHeartbeatRequest(
                nodeId, poolId, hostname, provider, status,
                totalCpu, usedCpu, totalMemoryMb, usedMemoryMb,
                effectiveTotalGpu, effectiveUsedGpu, effectiveGpuModel, imageIds);
    }

    private static List<String> parseImages(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(part -> !part.isEmpty())
                .toList();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String hostname() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (Exception ignored) {
            return "unknown-node";
        }
    }
}
