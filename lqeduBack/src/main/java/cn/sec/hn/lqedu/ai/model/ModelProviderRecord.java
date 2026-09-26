package cn.sec.hn.lqedu.ai.model;

import java.util.UUID;

public record ModelProviderRecord(
        UUID id,
        String code,
        String name,
        String baseUrl,
        String apiKeyRef,
        boolean enabled
) {
}