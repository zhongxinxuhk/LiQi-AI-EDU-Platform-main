package cn.sec.hn.lqedu.assignment;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record SubmissionResponse(
        UUID id,
        UUID assignmentId,
        UUID studentId,
        String studentName,
        String content,
        String fileUrl,
        String status,
        OffsetDateTime submittedAt,
        UUID gradedBy,
        BigDecimal score,
        String feedback,
        OffsetDateTime gradedAt
) {
}