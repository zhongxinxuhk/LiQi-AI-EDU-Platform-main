package cn.sec.hn.lqedu.iam;

import java.util.UUID;

public record ExternalIdentityProfileRecord(
        UUID identityId,
        String identityNumber,
        String schoolName,
        String collegeName,
        String majorName
) {
}
