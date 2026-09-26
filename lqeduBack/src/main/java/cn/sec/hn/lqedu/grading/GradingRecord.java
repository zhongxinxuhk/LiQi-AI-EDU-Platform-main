package cn.sec.hn.lqedu.grading;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record GradingRecord(
        UUID id,
        UUID submissionId,
        String mode,
        BigDecimal score,
        String detail,
        String status,
        OffsetDateTime createdAt,
        OffsetDateTime finishedAt
) {
}