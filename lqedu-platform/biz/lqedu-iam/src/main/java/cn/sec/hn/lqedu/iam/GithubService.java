package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.error.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.util.List;

/**
 * GitHub OAuth App 授权码登录。
 *
 * <p>GitHub 的 token 接口默认返回 form-urlencoded，必须通过 {@code Accept: application/json}
 * 获取 JSON；用户信息接口要求 User-Agent。</p>
 */
@Service
public class GithubService extends AbstractOAuth2IdpService {

    private static final OAuth2Provider PROVIDER = new OAuth2Provider(
            "GITHUB",
            "github",
            "GitHub",
            "https://github.com/login/oauth/authorize",
            "https://github.com/login/oauth/access_token",
            "https://api.github.com/user",
            "read:user user:email",
            "client_id",
            true
    );

    public GithubService(RestClient.Builder restClientBuilder, ObjectMapper objectMapper) {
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
        form.add("client_id", requireText(idp.clientId(), "GitHub 身份源未配置 Client ID。"));
        form.add("client_secret", requireText(idp.secret(), "GitHub 身份源未配置 Client Secret。"));
        form.add("code", code);
        form.add("redirect_uri", redirectUri);

        JsonNode response = postForm(
                tokenUrl(idp),
                form,
                headers -> headers.setAccept(List.of(MediaType.APPLICATION_JSON)),
                "GitHub token 换取失败");
        String error = text(response, "error");
        if (error != null) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "GitHub token 换取失败：" + firstText(text(response, "error_description"), error));
        }
        String accessToken = text(response, "access_token");
        if (accessToken == null) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "GitHub 未返回 access_token。");
        }
        return new Token(accessToken, null, response);
    }

    @Override
    protected OAuth2User fetchUser(IdpContext idp, Token token) {
        JsonNode response = getJson(
                userinfoUrl(idp),
                headers -> {
                    headers.setBearerAuth(token.accessToken());
                    headers.setAccept(List.of(MediaType.parseMediaType("application/vnd.github+json")));
                    headers.set("User-Agent", "lqedu-iam");
                },
                "GitHub 用户信息获取失败");
        String id = text(response, "id");
        String login = text(response, "login");
        String name = text(response, "name");
        if (id == null) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "GitHub 未返回用户 ID。");
        }
        return new OAuth2User(
                id,
                id,
                null,
                null,
                firstText(login, id),
                firstText(name, login, id),
                text(response, "avatar_url"),
                text(response, "email"),
                null,
                null,
                raw(response)
        );
    }
}
