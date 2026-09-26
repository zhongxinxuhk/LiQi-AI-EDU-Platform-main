package cn.sec.hn.lqedu.lab;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ExperimentTemplateResponse(
        UUID id,
        UUID courseId,
        UUID chapterId,
        String title,
        String type,
        UUID imageId,
        String imageName,
        UUID datasetId,
        String datasetName,
        int cpuMilli,
        int memoryMb,
        int gpu,
        String instructions,
        String status,
        UUID createdBy,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}