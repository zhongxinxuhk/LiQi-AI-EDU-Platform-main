package cn.sec.hn.lqedu.course;

import java.time.OffsetDateTime;
import java.util.UUID;

public record CourseRecord(
        UUID id,
        UUID schoolId,
        String code,
        String name,
        String description,
        String status,
        UUID createdBy,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        long teacherCount,
        long classCount,
        long studentCount
) {
}