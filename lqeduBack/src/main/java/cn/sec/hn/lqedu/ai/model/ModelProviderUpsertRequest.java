package cn.sec.hn.lqedu.ai.model;

public record ModelProviderUpsertRequest(
        String code,
        String name,
        String baseUrl,
        String apiKeyRef
) {
}