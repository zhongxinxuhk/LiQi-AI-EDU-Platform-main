package cn.sec.hn.lqedu.course;

import java.util.UUID;

/** 章节创建/更新请求。创建时 courseId 由路径决定；此处不重复携带。 */
public record CourseChapterUpsertRequest(
        UUID parentId,
        String title,
        String description,
        Integer sortOrder
) {
}