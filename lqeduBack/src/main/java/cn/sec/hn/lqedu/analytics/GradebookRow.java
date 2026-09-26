package cn.sec.hn.lqedu.analytics;

import java.math.BigDecimal;
import java.util.UUID;

public record GradebookRow(
        UUID studentId,
        String studentName,
        String username,
        long submissionCount,
        long gradedCount,
        long missingCount,
        BigDecimal averageScore
) {
}