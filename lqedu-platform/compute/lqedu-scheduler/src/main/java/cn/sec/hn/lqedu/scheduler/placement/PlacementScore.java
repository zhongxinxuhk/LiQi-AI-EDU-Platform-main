package cn.sec.hn.lqedu.scheduler.placement;

/**
 * 单个候选节点的得分明细 [TD-6.3]。
 */
public record PlacementScore(
        double utilization,
        double fragmentation,
        double affinity,
        double risk,
        double score) {
}
