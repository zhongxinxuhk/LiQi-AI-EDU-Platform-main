package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.error.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * 魔搭社区 OAuth 授权码登录。
 */
@Service
public class ModelScopeService extends AbstractOAuth2IdpService {

    private static final OAuth2Provider PROVIDER = new OAuth2Provider(
            "MODELSCOPE",
            "modelscope",
            "魔搭社区",
            "https://modelscope.cn/oauth/authorize",
            "https://modelscope.cn/oauth/token",
            "https://modelscope.cn/api/v1/users/me",
            "openid profile email",
            "client_id",
            true
    );

    public ModelScopeService(RestClient.Builder restClientBuilder, ObjectMapper objectMapper) {
        super(restClientBuilder, objectMapper);
    }

    @Override
    protected OAuth2Provider provider() {
        return PROVIDER;
    }

    @Override
    protected Token exchangeToken(IdpContext idp, String code, String redirectUri) {
        MultiValueMap<String, String> form = form();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("client_id", requireText(idp.clientId(), "魔搭社区身份源未配置 Client ID。"));
        form.add("client_secret", requireText(idp.secret(), "魔搭社区身份源未配置 Client Secret。"));
        form.add("redirect_uri", redirectUri);

        JsonNode response = postForm(tokenUrl(idp), form, null, "魔搭社区 token 换取失败");
        String error = text(response, "error");
        if (error != null) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "魔搭社区 token 换取失败：" + firstText(text(response, "error_description"), error));
        }
        String accessToken = text(response, "access_token", "data.access_token");
        if (accessToken == null) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "魔搭社区未返回 access_token。");
        }
        return new Token(accessToken, null, response);
    }

    @Override
    protected OAuth2User fetchUser(IdpContext idp, Token token) {
        JsonNode response = getJson(
                userinfoUrl(idp),
                headers -> headers.setBearerAuth(token.accessToken()),
                "魔搭社区用户信息获取失败");
        JsonNode data = response.path("data").isObject() ? response.path("data") : response;
        String id = text(data, "id", "user_id", "uid");
        String username = text(data, "username", "login");
        String displayName = text(data, "name", "nickname");
        if (id == null) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "魔搭社区未返回用户 ID。");
        }
        return new OAuth2User(
                id,
                id,
                null,
                null,
                firstText(username, id),
                firstText(displayName, username, id),
                text(data, "avatar_url", "avatar"),
                text(data, "email"),
                text(data, "phone", "mobile"),
                text(data, "organization", "company"),
                raw(data)
        );
    }
}
