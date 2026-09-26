package cn.sec.hn.lqedu.course;

import java.util.UUID;

public record CourseClassRecord(
        UUID courseId,
        UUID classId,
        String status
) {
}