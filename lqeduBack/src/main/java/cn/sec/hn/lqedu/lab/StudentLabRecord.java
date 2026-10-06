package cn.sec.hn.lqedu.lab;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 学生可见的实验模板行（跨课程目录）。
 *
 * <p>与 {@link ExperimentTemplateRecord} 的区别：本记录只承载「发布态 + 本人选课」可见的行，
 * 且附带课程名称 —— 学生端目录按课程展示，不能再回查课程表逐条取名（N+1）。
 */
public record StudentLabRecord(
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
