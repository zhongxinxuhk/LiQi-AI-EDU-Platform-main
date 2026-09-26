package cn.sec.hn.lqedu.lab;

import java.time.OffsetDateTime;
import java.util.UUID;

public record DatasetResponse(
        UUID id,
        String name,
        String scope,
        UUID courseId,
        int version,
        String bucketRef,
        String description,
        UUID ownerId,
        String status,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}