package cn.sec.hn.lqedu.course;

import java.util.UUID;

public record CourseTeacherResponse(
        UUID userId,
        String name,
        String roleLabel,
        String status
) {
}