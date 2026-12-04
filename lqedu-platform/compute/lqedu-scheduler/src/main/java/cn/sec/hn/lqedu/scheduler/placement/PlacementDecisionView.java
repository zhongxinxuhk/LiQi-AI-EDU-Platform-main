package cn.sec.hn.lqedu.scheduler.placement;

import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

/**
 * 放置决策 API 视图；scoreDetail 直接返回 JSON 对象而非转义字符串。
 */
public record PlacementDecisionView(
        UUID id,
        UUID jobId,
        String nodeId,
        String poolId,
        double score,
        int candidateCount,
        JsonNode scoreDetail,
        Instant createdAt) {
}
