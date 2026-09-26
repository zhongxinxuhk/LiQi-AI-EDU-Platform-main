package cn.sec.hn.lqedu.ai.model;

import java.util.UUID;

public record AiModelUpsertRequest(
        UUID providerId,
        String code,
        String name,
        Integer maxTokens
) {
}