package cn.sec.hn.lqedu.course;

import java.util.List;
import java.util.UUID;

/** 课程教师关系批量变更请求。 */
public record CourseTeacherUpdateRequest(
        UUID operatorId,
        List<UUID> userIds
) {
}