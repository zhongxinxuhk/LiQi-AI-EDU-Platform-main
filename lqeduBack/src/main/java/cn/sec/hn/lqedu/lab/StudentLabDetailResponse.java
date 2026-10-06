package cn.sec.hn.lqedu.lab;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 学生实验详情。
 *
 * <p>{@code notIntegrated} 是后端对「模板暂无对应字段」的能力缺口声明，前端原样呈现
 * （沿用第 2/3 期偏好与学业档案的约定：缺口由后端声明，前端不凭印象写死）。
 */
public record StudentLabDetailResponse(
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
        OffsetDateTime updatedAt,
        List<String> notIntegrated
) {
}
