package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.AuthRole;

import java.util.Map;

/**
 * 协议适配器完成一次认证后返回的规范化身份，不包含任何 token。
 */
public record AuthenticatedIdentity(
        String provider,
        String externalSubjectId,
        String providerUserId,
        String openId,
        String unionId,
        String tenantKey,
        String employeeNo,
        String usernameSeed,
        String displayName,
        String displayNameEn,
        String avatarUrl,
        String mobile,
        String email,
        String departmentInfo,
        String identityNumber,
        String schoolName,
        String collegeName,
        String majorName,
        AuthRole role,
        String displayLabel,
        Map<String, Object> rawProfile
) {
}