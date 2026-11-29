package cn.sec.hn.lqedu.analytics;

import java.math.BigDecimal;
import java.util.UUID;

/** 作业保留原始分均值；考试均分是已发布答卷得分总和占对应满分总和的百分比。 */
public record GradebookRow(
        UUID studentId,
        String studentName,
        String username,
        long submissionCount,
        long gradedCount,
        long missingCount,
        BigDecimal averageScore,
        long examGradedCount,
        BigDecimal examAverageScore
) {
}
