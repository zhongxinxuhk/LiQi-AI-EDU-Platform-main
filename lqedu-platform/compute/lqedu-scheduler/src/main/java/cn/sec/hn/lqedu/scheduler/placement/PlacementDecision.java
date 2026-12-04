package cn.sec.hn.lqedu.scheduler.placement;

import java.time.Instant;
import java.util.UUID;

/**
 * 放置决策审计 [TD-6.1]；score_detail 保存候选与权重明细，便于复盘。
 */
public record PlacementDecision(
        UUID id,
        UUID jobId,
        String nodeId,
        String poolId,
        double score,
        int candidateCount,
        String scoreDetail,
        Instant createdAt) {
}
