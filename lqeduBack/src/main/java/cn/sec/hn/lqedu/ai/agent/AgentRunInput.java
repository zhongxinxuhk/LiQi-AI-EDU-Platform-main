package cn.sec.hn.lqedu.ai.agent;

import java.util.UUID;

public record AgentRunInput(
        java.util.UUID flowId,
        String input
) {
}