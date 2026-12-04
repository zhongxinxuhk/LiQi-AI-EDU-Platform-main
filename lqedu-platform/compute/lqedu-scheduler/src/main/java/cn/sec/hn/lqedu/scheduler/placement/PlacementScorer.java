package cn.sec.hn.lqedu.scheduler.placement;

import cn.sec.hn.lqedu.scheduler.job.SchedJob;
import cn.sec.hn.lqedu.scheduler.resource.NodeResourceView;

/**
 * Score(t,n) = w1·U + w2·(1−F) + w3·A − w4·R [TD-6.3]。
 *
 * <p>U 为节点当前平均利用率（鼓励装箱），F 为剩余 CPU/内存/GPU 比例离散度
 * （越小越均衡），A 为镜像亲和（节点声明该镜像为 1，否则中性 0.5），
 * R 为本次申请占节点总资源的比例（大作业风险更高）。
 */
public final class PlacementScorer {

    private PlacementScorer() {
    }

    public static PlacementScore score(SchedJob job, NodeResourceView node,
                                       PlacementWeights weights) {
        double cpuUsed = ratio(node.usedCpuCores(), node.totalCpuCores());
        double memoryUsed = ratio(node.usedMemoryMb(), node.totalMemoryMb());
        boolean hasGpu = node.totalGpuCount() > 0;
        double gpuUsed = hasGpu ? ratio(node.usedGpuCount(), node.totalGpuCount()) : 0;

        double utilization = hasGpu
                ? (cpuUsed + memoryUsed + gpuUsed) / 3.0
                : (cpuUsed + memoryUsed) / 2.0;

        double cpuFree = 1 - cpuUsed;
        double memoryFree = 1 - memoryUsed;
        double fragmentation;
        if (hasGpu) {
            double gpuFree = 1 - gpuUsed;
            fragmentation = max(cpuFree, memoryFree, gpuFree) - min(cpuFree, memoryFree, gpuFree);
        } else {
            fragmentation = Math.abs(cpuFree - memoryFree);
        }

        double affinity = node.hasImage(job.imageId()) ? 1.0 : 0.5;
        double cpuFootprint = ratio(job.cpuCores(), node.totalCpuCores());
        double memoryFootprint = ratio(job.memoryMb(), node.totalMemoryMb());
        double risk = hasGpu
                ? (cpuFootprint + memoryFootprint + ratio(job.gpuCount(), node.totalGpuCount())) / 3.0
                : (cpuFootprint + memoryFootprint) / 2.0;

        double score = weights.utilization() * utilization
                + weights.fragmentation() * (1 - fragmentation)
                + weights.affinity() * affinity
                - weights.risk() * risk;
        return new PlacementScore(round(utilization), round(fragmentation), round(affinity),
                round(risk), round(score));
    }

    private static double ratio(int used, int total) {
        return total <= 0 ? 0 : (double) used / total;
    }

    private static double max(double... values) {
        double result = values[0];
        for (double value : values) {
            result = Math.max(result, value);
        }
        return result;
    }

    private static double min(double... values) {
        double result = values[0];
        for (double value : values) {
            result = Math.min(result, value);
        }
        return result;
    }

    private static double round(double value) {
        return Math.round(value * 1_000_000d) / 1_000_000d;
    }
}
