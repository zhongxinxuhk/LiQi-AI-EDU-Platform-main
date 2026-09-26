package cn.sec.hn.lqedu.course;

import java.util.UUID;

public record CourseChapterRecord(
        UUID id,
        UUID courseId,
        UUID parentId,
        String title,
        String description,
        int sortOrder,
        String status,
        long resourceCount,
        long childCount
) {
}