package cn.sec.hn.lqedu.lab;

import java.util.UUID;

public record ExperimentTemplateUpsertRequest(
        UUID courseId,
        UUID chapterId,
        String title,
        String type,
        UUID imageId,
        UUID datasetId,
        Integer cpuMilli,
        Integer memoryMb,
        Integer gpu,
        String instructions
) {
}