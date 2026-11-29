package cn.sec.hn.lqedu.profile;

import java.math.BigDecimal;

/**
 * 学业统计汇总。
 *
 * <p><b>只包含可由现有数据算出的量。</b>学业绩点（GPA）与学分进度不在此列 ——
 * 库里没有课程学分字段，也没有绩点换算规则，算不出来就如实声明「未接入」
 * （见 {@link StudentProfileSummaryResponse#notIntegrated}），不用近似值冒充。
 *
 * @param averageScore          百分制加权均分（Σ得分 / Σ满分 × 100）；<b>无已评分作业时为 null</b>
 * @param gradedCourseCount     有已评分记录的课程数（对应前端「已修课程」数据位）
 * @param enrolledCourseCount   在学课程数（课程已绑定到学生所在班级的企业口径）
 * @param submissionCount       已提交作业次数
 * @param gradedSubmissionCount 已评分作业次数
 * @param pendingSubmissionCount 待批改作业次数（submissionCount - gradedSubmissionCount）
 * @param examGradedCount       当前可见课程中本人已发布的考试成绩数
 * @param examAverageScore      已发布考试的百分制加权均分，无可计算的成绩时为 null
 */
public record ScoreSummaryResponse(
        BigDecimal averageScore,
        int gradedCourseCount,
        int enrolledCourseCount,
        int submissionCount,
        int gradedSubmissionCount,
        int pendingSubmissionCount,
        int examGradedCount,
        BigDecimal examAverageScore
) {
}
