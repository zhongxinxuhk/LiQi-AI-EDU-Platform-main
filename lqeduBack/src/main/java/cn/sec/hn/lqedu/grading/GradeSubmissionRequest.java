package cn.sec.hn.lqedu.grading;

import java.math.BigDecimal;

public record GradeSubmissionRequest(
        BigDecimal score,
        String feedback
) {
}