package cn.sec.hn.lqedu.academic;

import java.util.UUID;

public record StudentSearchResponse(
        UUID userId,
        String username,
        String displayNameZh,
        String displayNameEn,
        String identityNumber,
        String mobile,
        String email,
        String schoolName,
        String collegeName,
        String majorName,
        UUID primaryClassId,
        String primaryClassName,
        String status
) {
}
