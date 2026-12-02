package cn.sec.hn.lqedu.common.dto;

import java.util.UUID;

public record ExternalIdentityResponse(
        UUID id,
        String provider,
        String externalSubjectId,
        String providerUserId,
        String openId,
        String unionId,
        String tenantKey,
        String employeeNo,
        String displayLabel,
        String identityNumber,
        String schoolName,
        String collegeName,
        String majorName,
        String status
) {
}
