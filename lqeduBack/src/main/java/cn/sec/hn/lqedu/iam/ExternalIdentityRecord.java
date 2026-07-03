package cn.sec.hn.lqedu.iam;

import java.util.UUID;

public record ExternalIdentityRecord(
        UUID id,
        UUID userId,
        String provider,
        String externalSubjectId,
        String providerUserId,
        String openId,
        String unionId,
        String tenantKey,
        String employeeNo,
        String displayLabel,
        String status
) {
}
