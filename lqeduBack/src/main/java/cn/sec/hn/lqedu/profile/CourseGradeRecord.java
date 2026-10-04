package cn.sec.hn.lqedu.profile;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * 单门课程的成绩聚合（持久层行记录）。
 *
 * <p>来源是「学生本人已提交的作业」：{@code edu_submission} → {@code edu_assignment} →
 * {@code edu_course}。用 {@code SUM(score) / SUM(total_score)} 而不是「各次作业百分制
 * 再平均」，是因为不同作业满分不同（{@code edu_assignment.total_score} 可配），
 * 按满分加权才是无歧义的均分口径。
 *
 * @param courseId       课程 ID
 * @param courseCode     课程编码
 * @param courseName     课程名称
 * @param submittedCount 已提交作业次数
 * @param gradedCount    已评分作业次数（{@code score IS NOT NULL}）
 * @param scoreSum       已评分作业的得分之和
 * @param totalSum       已评分作业的满分之和
 */
public record CourseGradeRecord(
        UUID courseId,
        String courseCode,
        String courseName,
        int submittedCount,
        int gradedCount,
        BigDecimal scoreSum,
        BigDecimal totalSum
) {

    /**
     * 百分制均分。
     *
     * <p>没有已评分作业时返回 {@code null} 而不是 0：0 分与「尚无成绩」是两件事，
     * 前端据此显示「暂无成绩」，不得把未评分渲染成 0。
     */
    public BigDecimal averageScore() {
        if (gradedCount <= 0 || totalSum == null || totalSum.signum() <= 0) {
            return null;
        }
        return scoreSum.multiply(BigDecimal.valueOf(100))
                .divide(totalSum, 2, java.math.RoundingMode.HALF_UP);
    }
}
