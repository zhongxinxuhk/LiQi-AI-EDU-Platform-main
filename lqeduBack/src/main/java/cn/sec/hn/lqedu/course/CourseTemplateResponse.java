package cn.sec.hn.lqedu.course;

import java.time.OffsetDateTime;
import java.util.UUID;

public record CourseTemplateResponse(
        UUID id,
        String name,
        String description,
        String status,
        long chapterCount,
        long experimentCount,
        long usageCount,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}
