package cn.sec.hn.lqedu.schedule;

import java.util.UUID;

/**
 * 单个课表时段。
 *
 * @param id          时段主键
 * @param courseId    课程 ID
 * @param courseCode  课程编码（展示用，来自 {@code edu_course.code}）
 * @param courseName  课程名称
 * @param classId     班级 ID；为 null 表示「整门课程统一排课」
 * @param className   班级名称；为 null 时前端不展示班级标签
 * @param teacherId   授课教师 ID；可能为 null（未指定教师）
 * @param teacherName 教师姓名；无法解析时为 null，前端不编造
 * @param weekday     星期几，1=周一 … 7=周日
 * @param period      第几节，1 起
 * @param room        教室；可能为 null
 * @param startWeek   起始教学周
 * @param endWeek     结束教学周
 */
public record ScheduleSlotResponse(
        UUID id,
        UUID courseId,
        String courseCode,
        String courseName,
        UUID classId,
        String className,
        UUID teacherId,
        String teacherName,
        int weekday,
        int period,
        String room,
        int startWeek,
        int endWeek
) {
}
