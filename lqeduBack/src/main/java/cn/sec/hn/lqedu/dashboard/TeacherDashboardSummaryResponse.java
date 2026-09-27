package cn.sec.hn.lqedu.dashboard;

import java.util.List;
import java.util.UUID;

/**
 * 教师教学工作台聚合响应。
 *
 * <p>对应方案文档 §4.1「教师·教学工作台」新增聚合接口
 * {@code GET /api/admin/teachers/{teacherId}/dashboard}，
 * 用于替换前端 {@code app/teacher/dashboard/page.tsx} 中写死的
 * {@code STATS / GRADING_TASKS / STUDENT_ALERTS / COURSES} 四组常量。
 *
 * <p>设计原则：只返回能从现有表中真实算出的字段；无法真实取得的
 * 指标（学情预警、AI 调用量趋势等）一律不返回数字，改由
 * {@link #notIntegrated} 显式声明「未接入」，禁止用假数据填充。
 */
public record TeacherDashboardSummaryResponse(
        UUID teacherId,
        long courseCount,
        long activeCourseCount,
        long assignmentCount,
        long publishedAssignmentCount,
        long studentCount,
        long pendingGradingCount,
        List<CourseBrief> courses,
        List<String> notIntegrated
) {

    /** 课程卡片数据，学生数取该课程关联班级的有效学生去重数。 */
    public record CourseBrief(
            UUID id,
            String code,
            String name,
            String status,
            long studentCount
    ) {
    }
}
