package cn.sec.hn.lqedu.auth;

import java.time.OffsetDateTime;

/** 登记登录挑战的请求体（P1-12，由前端 BFF 调用）。 */
public record AuthChallengeCreateRequest(
        String challengeId,
        String nonce,
        String role,
        OffsetDateTime expiresAt) {
}