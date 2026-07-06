package cn.sec.hn.lqedu.iam;

public record EmailVerificationCodeResponse(
        boolean success,
        String email,
        int expiresInSeconds,
        int cooldownSeconds
) {
}
