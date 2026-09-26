package cn.sec.hn.lqedu.ai.model;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ChatResponse(
        String reply,
        String modelCode,
        int inputTokens,
        int outputTokens
) {
}