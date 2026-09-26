package cn.sec.hn.lqedu.course;

import java.util.UUID;

public record CourseClassResponse(
        UUID classId,
        String status
) {
}