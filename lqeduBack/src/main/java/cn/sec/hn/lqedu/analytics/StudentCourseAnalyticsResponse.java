package cn.sec.hn.lqedu.analytics;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record StudentCourseAnalyticsResponse(
        UUID courseId,
        String courseName,
        long totalAssignments,
        long submittedCount,
        BigDecimal averageScore,
        List<AssignmentProgress> items
) {
    public record AssignmentProgress(
            UUID assignmentId,
            String title,
            BigDecimal totalScore,
            boolean submitted,
            BigDecimal myScore,
            String status
    ) {
    }
}