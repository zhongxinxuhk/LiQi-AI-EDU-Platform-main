package cn.sec.hn.lqedu.iam;

public record RegisterRequest(
        String username,
        String password,
        AuthRole role,
        String displayNameZh,
        String displayNameEn,
        String mobile,
        String email,
        String emailCode,
        String schoolName,
        String collegeName,
        String majorName
) {
}
