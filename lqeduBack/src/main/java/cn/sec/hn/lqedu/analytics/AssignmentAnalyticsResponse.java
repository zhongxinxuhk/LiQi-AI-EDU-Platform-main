package cn.sec.hn.lqedu.analytics;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record AssignmentAnalyticsResponse(
        UUID assignmentId,
        String title,
        long submissionCount,
        long gradedCount,
        BigDecimal averageScore,
        BigDecimal highestScore,
        BigDecimal lowestScore,
        List<ScoreBand> bands
) {
}