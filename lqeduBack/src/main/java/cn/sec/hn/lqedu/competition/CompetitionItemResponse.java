package cn.sec.hn.lqedu.competition;

import java.time.OffsetDateTime;
import java.util.UUID;

/** 单场竞赛的学生视角响应。{@code status} 为 {@link CompetitionStatus} 的枚举名。 */
public record CompetitionItemResponse(
        UUID id,
        String title,
        String description,
        String status,
        int minTeamSize,
        int maxTeamSize,
        OffsetDateTime registerDeadline
) {
}
