package cn.sec.hn.lqedu.ai.model;

import java.time.OffsetDateTime;
import java.util.UUID;

public record PromptTemplateRecord(
        UUID id,
        String code,
        String title,
        String template,
        String status,
        UUID createdBy,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}