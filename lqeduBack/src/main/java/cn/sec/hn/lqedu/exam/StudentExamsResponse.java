package cn.sec.hn.lqedu.exam;

import java.util.List;
import java.util.UUID;

/** 学生考试列表响应（含「未接入」能力声明）。 */
public record StudentExamsResponse(
        UUID studentId,
        List<ExamItemResponse> exams,
        List<String> notIntegrated
) {
}
