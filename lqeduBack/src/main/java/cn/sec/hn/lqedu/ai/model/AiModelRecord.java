package cn.sec.hn.lqedu.ai.model;

import java.util.UUID;

public record AiModelRecord(
        UUID id,
        UUID providerId,
        String providerName,
        String code,
        String name,
        int maxTokens,
        boolean enabled
) {
}