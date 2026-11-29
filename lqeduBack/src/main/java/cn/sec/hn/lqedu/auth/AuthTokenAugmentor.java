package cn.sec.hn.lqedu.auth;

import cn.sec.hn.lqedu.iam.IdentityResponse;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import org.springframework.stereotype.Component;

/**
 * 给「会建立 BFF 会话」的身份应答（登录 / 注册 / 两个 OAuth 回调）附加 {@code authTokens}。
 *
 * <p>终态（子束 4）下必定附加；追加字段时<b>保持原有平铺字段不变</b> ——
 * 老版本 BFF 仍可按旧契约解析，升级顺序无强依赖。
 */
@Component
public class AuthTokenAugmentor {

    private final AuthTokenService tokenService;

    public AuthTokenAugmentor(AuthTokenService tokenService) {
        this.tokenService = tokenService;
    }

    /** 交给 MVC 的 JSON 转换器序列化，避免把 Jackson 2 的树节点交给 Jackson 3。 */
    public record Response(@JsonUnwrapped IdentityResponse identity, AuthTokenPair authTokens) {
    }

    public Response withAuthTokens(IdentityResponse identity, String deviceId) {
        AuthTokenPair tokens = tokenService.issuePair(
                identity.userId(),
                identity.username(),
                identity.roles().stream().map(Enum::name).toList(),
                clean(deviceId));
        return new Response(identity, tokens);
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
