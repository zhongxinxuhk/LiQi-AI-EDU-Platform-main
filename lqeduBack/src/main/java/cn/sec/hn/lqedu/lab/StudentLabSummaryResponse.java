package cn.sec.hn.lqedu.lab;

import java.time.OffsetDateTime;
import java.util.UUID;

/** 学生实验目录的列表项。字段全部来自 {@code edu_experiment_template} 及其关联的真实数据。 */
public record StudentLabSummaryResponse(
        UUID id,
        UUID courseId,
        String courseName,
        String title,
        String type,
        String imageName,
        String datasetName,
        int cpuMilli,
        int memoryMb,
        int gpu,
        String instructions,
        OffsetDateTime updatedAt
) {
}
