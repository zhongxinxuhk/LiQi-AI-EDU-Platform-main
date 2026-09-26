package cn.sec.hn.lqedu.course;

import java.util.List;
import java.util.UUID;

/** 课程班级关系批量变更请求。 */
public record CourseClassUpdateRequest(
        UUID operatorId,
        List<UUID> classIds
) {
}