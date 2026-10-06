package cn.sec.hn.lqedu.exam;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 单场考试的学生视角响应。{@code status} 为 {@link StudentExamStatus} 的枚举名。 */
public record ExamItemResponse(
        UUID id,
        String title,
        int durationMinutes,
        BigDecimal totalScore,
        String status,
        BigDecimal score,
        OffsetDateTime startAt
) {
}
