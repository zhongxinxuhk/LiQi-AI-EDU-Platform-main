package cn.sec.hn.lqedu.provider;

public record NodeSnapshot(
        String nodeId,
        String poolId,
        String status,
        int totalCpuCores,
        int freeCpuCores,
        long totalMemoryMb,
        long freeMemoryMb,
        int totalGpuCount,
        int freeGpuCount
) {
}
