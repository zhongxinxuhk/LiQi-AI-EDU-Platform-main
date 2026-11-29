package cn.sec.hn.lqedu.iam;

import java.util.UUID;

public record ExternalIdentityProfileRequest(
        UUID identityId,
        String identityNumber,
        String schoolName,
        String collegeName,
        String majorName
) {
}
