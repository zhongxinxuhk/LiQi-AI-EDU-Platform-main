package cn.sec.hn.lqedu.auth;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 校验通过后的令牌载荷（P0-2 子束 1）。
 *
 * @param deviceId 登录设备标识；BFF 尚未上送设备号时为 {@code null}（子束 2 前为已知边界）
 */
public record AuthTokenClaims(
        UUID userId,
        String username,
        List<String> roles,
        String deviceId,
        AuthTokenType type,
        Instant issuedAt,
        Instant expiresAt
) {
}
