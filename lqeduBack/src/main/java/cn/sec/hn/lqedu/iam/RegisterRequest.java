package cn.sec.hn.lqedu.iam;

public record RegisterRequest(
        String username,
        String password,
        String displayNameZh,
        String displayNameEn,
        String mobile,
        String email,
        String emailCode
) {
}
