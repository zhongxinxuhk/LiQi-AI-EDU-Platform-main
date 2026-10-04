package cn.sec.hn.lqedu.profile;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * 单门课程的百分制成绩。
 *
 * @param courseId       课程 ID
 * @param courseCode     课程编码
 * @param courseName     课程名称
 * @param submittedCount 已提交作业次数
 * @param gradedCount    已评分作业次数
 * @param averageScore   百分制均分；<b>尚无已评分作业时为 null</b>，前端显示「暂无成绩」而非 0
 */
public record CourseGradeResponse(
        UUID courseId,
        String courseCode,
        String courseName,
        int submittedCount,
        int gradedCount,
        BigDecimal averageScore
) {
}
