package cn.sec.hn.lqedu.ai.scoring;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record ScoringJobRecord(
        UUID id,
        UUID submissionId,
        String status,
        BigDecimal resultScore,
        String resultDetail,
        OffsetDateTime startedAt,
        OffsetDateTime finishedAt,
        OffsetDateTime createdAt
) {
}