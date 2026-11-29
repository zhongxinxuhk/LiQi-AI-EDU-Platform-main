package cn.sec.hn.lqedu.iam;

import java.util.UUID;

public record UserProfileRecord(
        UUID userId,
        String identityNumber,
        String schoolName,
        String collegeName,
        String majorName,
        String activeIdentityId
) {
}
