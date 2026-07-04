package cn.sec.hn.lqedu.iam;

import java.util.List;

public record UserProfileUpdateRequest(
        String displayNameZh,
        String displayNameEn,
        String avatarUrl,
        String mobile,
        String email,
        String departmentInfo,
        String identityNumber,
        String schoolName,
        String collegeName,
        String majorName,
        String activeIdentityId,
        List<ExternalIdentityProfileRequest> externalProfiles
) {
}
