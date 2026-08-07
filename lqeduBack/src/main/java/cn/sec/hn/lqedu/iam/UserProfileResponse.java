package cn.sec.hn.lqedu.iam;

public record UserProfileResponse(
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
        String activeIdentityId
) {
}
