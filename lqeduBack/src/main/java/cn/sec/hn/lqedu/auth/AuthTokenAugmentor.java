package cn.sec.hn.lqedu.auth;

import cn.sec.hn.lqedu.iam.IdentityResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

/**
 * 给「会建立 BFF 会话」的身份应答（登录 / 注册 / 两个 OAuth 回调）附加 {@code authTokens}。
 *
 * <p>legacy 模式原样返回（零行为变化）。dual / bearer 下追加字段而<b>保持原有平铺字段不变</b>，
 * 以便尚未升级的 BFF 继续按旧契约解析 —— 灰度期两端可独立升级、任意顺序。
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
        if (!tokenService.enabled()) {
            return identity;
        }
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
