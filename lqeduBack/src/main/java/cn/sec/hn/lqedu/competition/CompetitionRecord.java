package cn.sec.hn.lqedu.competition;

import java.time.OffsetDateTime;
import java.util.UUID;

/** 学生竞赛列表的持久层记录。 */
public record CompetitionRecord(
        UUID id,
        String title,
        String description,
        CompetitionStatus status,
        int minTeamSize,
        int maxTeamSize,
        OffsetDateTime registerDeadline
) {
}
