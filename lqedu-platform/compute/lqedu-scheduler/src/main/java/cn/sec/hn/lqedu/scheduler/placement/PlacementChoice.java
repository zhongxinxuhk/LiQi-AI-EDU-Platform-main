package cn.sec.hn.lqedu.scheduler.placement;

import java.util.UUID;

/**
 * 一次放置选择的内部结果。
 */
public record PlacementChoice(
        UUID decisionId,
        String nodeId,
        String poolId,
        double score,
        int candidateCount) {
}
