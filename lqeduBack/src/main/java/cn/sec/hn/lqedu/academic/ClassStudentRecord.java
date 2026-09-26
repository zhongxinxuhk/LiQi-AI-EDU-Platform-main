package cn.sec.hn.lqedu.academic;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ClassStudentRecord(
        UUID studentId,
        String username,
        String displayNameZh,
        String identityNumber,
        String mobile,
        String accountStatus,
        String membershipStatus,
        OffsetDateTime requestedAt
) {
}