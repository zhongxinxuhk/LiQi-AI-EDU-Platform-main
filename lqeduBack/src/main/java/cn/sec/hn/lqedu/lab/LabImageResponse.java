package cn.sec.hn.lqedu.lab;

import java.time.OffsetDateTime;
import java.util.UUID;

public record LabImageResponse(
        UUID id,
        String name,
        String tag,
        String framework,
        String dockerRef,
        String description,
        String status,
        UUID createdBy,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}