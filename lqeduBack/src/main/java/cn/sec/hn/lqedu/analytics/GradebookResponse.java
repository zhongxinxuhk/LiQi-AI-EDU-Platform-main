package cn.sec.hn.lqedu.analytics;

import java.util.List;
import java.util.UUID;

public record GradebookResponse(
        UUID courseId,
        String courseName,
        long totalAssignments,
        List<GradebookRow> rows
) {
}