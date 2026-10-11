package cn.sec.hn.lqedu.auth;

import cn.sec.hn.lqedu.iam.IdentityResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
    private final ObjectMapper objectMapper;

    public AuthTokenAugmentor(AuthTokenService tokenService, ObjectMapper objectMapper) {
        this.tokenService = tokenService;
        this.objectMapper = objectMapper;
    }

    public Object withAuthTokens(IdentityResponse identity, String deviceId) {
        ObjectNode node = objectMapper.valueToTree(identity);
        node.set("authTokens", objectMapper.valueToTree(tokenService.issuePair(
                identity.userId(),
                identity.username(),
                identity.roles().stream().map(Enum::name).toList(),
                clean(deviceId))));
        return node;
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
