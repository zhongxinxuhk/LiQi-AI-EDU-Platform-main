package cn.sec.hn.lqedu.ai.model;

import java.time.OffsetDateTime;
import java.util.UUID;

public record CallLogResponse(
        UUID id,
        String userName,
        String modelName,
        String providerName,
        String prompt,
        int inputTokens,
        int outputTokens,
        String status,
        String error,
        int latencyMs,
        OffsetDateTime createdAt
) {
}