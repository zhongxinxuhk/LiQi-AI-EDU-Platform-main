package cn.sec.hn.lqedu.ai.agent;

import java.util.UUID;

public record AgentFlowRecord(
        UUID id,
        String name,
        String description,
        String definition,
        String status,
        UUID courseId,
        UUID createdBy,
        long runCount
) {
}