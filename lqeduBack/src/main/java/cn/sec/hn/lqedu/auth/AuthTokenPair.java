package cn.sec.hn.lqedu.auth;

/**
 * 令牌对（登录 / 注册 / OAuth 回调应答与透明续期的载荷）。
 *
 * @param accessTokenExpiresIn  访问令牌有效期（秒）
 * @param refreshTokenExpiresIn 刷新令牌有效期（秒）
 */
public record AuthTokenPair(
        String accessToken,
        String refreshToken,
        long accessTokenExpiresIn,
        long refreshTokenExpiresIn
) {
}
