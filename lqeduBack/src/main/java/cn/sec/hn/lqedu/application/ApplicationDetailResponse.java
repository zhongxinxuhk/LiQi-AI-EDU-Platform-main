package cn.sec.hn.lqedu.application;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ApplicationDetailResponse(UUID id, UUID studentId, String studentName,
        String title, String category, String detail, String status, OffsetDateTime createdAt,
        String reviewComment, OffsetDateTime reviewedAt) {}
