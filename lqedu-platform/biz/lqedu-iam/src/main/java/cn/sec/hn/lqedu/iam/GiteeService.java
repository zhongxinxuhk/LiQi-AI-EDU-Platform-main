package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.error.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * Gitee OAuth 应用授权码登录。
 */
@Service
public class GiteeService extends AbstractOAuth2IdpService {

    private static final OAuth2Provider PROVIDER = new OAuth2Provider(
            "GITEE",
            "gitee",
            "Gitee",
            "https://gitee.com/oauth/authorize",
            "https://gitee.com/oauth/token",
            "https://gitee.com/api/v5/user",
            "user_info",
            "client_id",
            true
    );

    public GiteeService(RestClient.Builder restClientBuilder, ObjectMapper objectMapper) {
        super(restClientBuilder, objectMapper);
    }

    @Override
    protected OAuth2Provider provider() {
        return PROVIDER;
    }

    @Override
    protected Token exchangeToken(IdpContext idp, String code, String redirectUri) {
        String url = appendQuery(
                appendQuery(
                        appendQuery(
                                appendQuery(
                                        appendQuery(tokenUrl(idp),
                                                "grant_type", "authorization_code"),
                                        "code", code),
                                "client_id", requireText(idp.clientId(), "Gitee 身份源未配置 Client ID。")),
                        "redirect_uri", redirectUri),
                "client_secret", requireText(idp.secret(), "Gitee 身份源未配置 Client Secret。"));

        JsonNode response = postForm(url, form(), null, "Gitee token 换取失败");
        String error = text(response, "error");
        if (error != null) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "Gitee token 换取失败：" + firstText(text(response, "error_description"), error));
        }
        String accessToken = text(response, "access_token");
        if (accessToken == null) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Gitee 未返回 access_token。");
        }
        return new Token(accessToken, null, response);
    }

    @Override
    protected OAuth2User fetchUser(IdpContext idp, Token token) {
        String url = appendQuery(userinfoUrl(idp), "access_token", token.accessToken());
        JsonNode response = getJson(url, null, "Gitee 用户信息获取失败");
        String id = text(response, "id", "user_id");
        String login = text(response, "login", "username");
        if (id == null) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Gitee 未返回用户 ID。");
        }
        return new OAuth2User(
                id,
                id,
                null,
                null,
                firstText(login, id),
                firstText(text(response, "name"), login, id),
                text(response, "avatar_url", "avatar"),
                text(response, "email"),
                null,
                null,
                raw(response)
        );
    }
}
