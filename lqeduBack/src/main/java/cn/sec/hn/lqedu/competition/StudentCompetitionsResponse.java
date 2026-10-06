package cn.sec.hn.lqedu.competition;

import java.util.List;
import java.util.UUID;

/** 学生竞赛列表响应（含「未接入」能力声明）。 */
public record StudentCompetitionsResponse(
        UUID studentId,
        List<CompetitionItemResponse> competitions,
        List<String> notIntegrated
) {
}
