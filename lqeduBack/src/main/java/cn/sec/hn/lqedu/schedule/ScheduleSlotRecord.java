package cn.sec.hn.lqedu.schedule;

import java.util.UUID;

/**
 * 课表时段持久层行记录（{@code edu_schedule_slot} 及其关联查询结果）。
 *
 * <p>与 {@link ScheduleSlotResponse} 字段一致，但两者刻意分开：
 * Repository 只依赖库表结构，接口层结构可独立演进（例如后续加「教室楼栋」而不动 SQL）。
 */
public record ScheduleSlotRecord(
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
