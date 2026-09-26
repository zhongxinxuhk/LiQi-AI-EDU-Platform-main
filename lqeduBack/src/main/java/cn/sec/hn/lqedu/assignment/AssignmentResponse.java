package cn.sec.hn.lqedu.assignment;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record AssignmentResponse(
        UUID id,
        UUID courseId,
        UUID chapterId,
        UUID templateId,
        String title,
        String type,
        String description,
        BigDecimal totalScore,
        OffsetDateTime deadline,
        String status,
        UUID createdBy,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        long submissionCount
) {
}