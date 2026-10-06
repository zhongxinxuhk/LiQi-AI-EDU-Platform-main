package cn.sec.hn.lqedu.compliance;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ComplianceItemResponse(
        UUID id,
        String category,
        String title,
        String description,
        String status,
        int sortOrder,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}
