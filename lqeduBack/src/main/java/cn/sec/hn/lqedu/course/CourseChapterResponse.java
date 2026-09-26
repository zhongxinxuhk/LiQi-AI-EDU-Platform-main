package cn.sec.hn.lqedu.course;

import java.util.List;
import java.util.UUID;

/** 章节响应，包含子章节树；student 视角下 resources 携带最新有效资源。 */
public record CourseChapterResponse(
        UUID id,
        UUID courseId,
        UUID parentId,
        String title,
        String description,
        int sortOrder,
        String status,
        long resourceCount,
        List<CourseChapterResponse> children,
        List<CourseResourceResponse> resources
) {
}