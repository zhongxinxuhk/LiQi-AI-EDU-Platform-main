package cn.sec.hn.lqedu.course;

import java.time.OffsetDateTime;
import java.util.UUID;

public record CourseResourceResponse(
        UUID id,
        UUID groupId,
        UUID courseId,
        UUID chapterId,
        String title,
        String type,
        String fileName,
        String mimeType,
        long sizeBytes,
        String url,
        int version,
        boolean isLatest,
        String status,
        UUID createdBy,
        OffsetDateTime createdAt
) {
}