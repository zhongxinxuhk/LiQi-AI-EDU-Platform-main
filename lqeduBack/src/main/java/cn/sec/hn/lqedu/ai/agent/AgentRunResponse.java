package cn.sec.hn.lqedu.ai.agent;

import java.time.OffsetDateTime;
import java.util.UUID;

public record AgentRunResponse(
        UUID id,
        UUID flowId,
        String flowName,
        UUID userId,
        String input,
        String status,
        String output,
        String error,
        OffsetDateTime startedAt,
        OffsetDateTime finishedAt,
        OffsetDateTime createdAt
) {
}