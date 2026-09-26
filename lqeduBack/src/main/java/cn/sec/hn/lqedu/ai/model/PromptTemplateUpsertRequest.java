package cn.sec.hn.lqedu.ai.model;

public record PromptTemplateUpsertRequest(
        String code,
        String title,
        String template
) {
}