package cn.sec.hn.lqedu.exam;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 学生考试列表的持久层记录（含学生视角状态与本人分数）。 */
public record ExamRecord(
        UUID id,
        String title,
        int durationMinutes,
        BigDecimal totalScore,
        OffsetDateTime startAt,
        BigDecimal score,
        StudentExamStatus studentStatus
) {
}
