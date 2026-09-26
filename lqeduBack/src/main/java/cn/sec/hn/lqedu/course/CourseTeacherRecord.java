package cn.sec.hn.lqedu.course;

import java.util.UUID;

public record CourseTeacherRecord(
        UUID courseId,
        UUID teacherId,
        String teacherName,
        String roleLabel,
        String status
) {
}