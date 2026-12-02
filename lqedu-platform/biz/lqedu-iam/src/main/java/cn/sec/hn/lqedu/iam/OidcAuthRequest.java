package cn.sec.hn.lqedu.iam;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * OIDC 授权请求的一次性上下文：state 只存哈希，nonce/PKCE 校验器只在回调期使用。
 */
public record OidcAuthRequest(
        String stateHash,
        UUID organizationId,
        UUID idpId,
        String redirectUri,
        String nonce,
        String codeVerifier,
        String codeChallenge,
        OffsetDateTime expiresAt
) {
}