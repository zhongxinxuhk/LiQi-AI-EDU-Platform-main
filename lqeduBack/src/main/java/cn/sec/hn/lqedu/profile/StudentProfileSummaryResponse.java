package cn.sec.hn.lqedu.profile;

import java.util.List;
import java.util.UUID;

/**
 * 个人中心聚合响应（第 3 期：跨课程成绩聚合 + 学习轨迹）。
 *
 * <p>{@code notIntegrated} 是一等字段，与第 1 / 2 期保持同一约定：后端显式声明
 * 「本页面涉及但尚无数据源的能力」，前端据此渲染「未接入」，而不是由前端各自猜。
 *
 * @param studentId     被查询学生（由前端 BFF 用会话身份填充，不接受前端传入）
 * @param score         学业统计汇总（只含可算量）
 * @param grades        逐课程作业成绩，按课程名升序
 * @param events        最近学习轨迹，按发生时间倒序
 * @param notIntegrated 尚未接入的能力说明
 * @param examGrades    按课程名升序列出的已发布考试成绩，包含只有考试成绩的课程
 */
public record StudentProfileSummaryResponse(
        UUID studentId,
        ScoreSummaryResponse score,
        List<CourseGradeResponse> grades,
        List<LearningEventResponse> events,
        List<String> notIntegrated,
        List<CourseExamGradeResponse> examGrades
) {
}
