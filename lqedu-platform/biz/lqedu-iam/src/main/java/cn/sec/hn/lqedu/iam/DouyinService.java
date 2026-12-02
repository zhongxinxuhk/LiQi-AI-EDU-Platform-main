package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.error.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 抖音开放平台网站应用授权码登录。
 *
 * <p>抖音使用 client_key/client_secret，token 接口为 JSON POST，
 * 用户信息通过 access_token + open_id 查询。</p>
 */
@Service
public class DouyinService extends AbstractOAuth2IdpService {

    private static final OAuth2Provider PROVIDER = new OAuth2Provider(
            "DOUYIN",
            "douyin",
            "抖音",
            "https://open.douyin.com/platform/oauth/connect/",
            "https://open.douyin.com/oauth/access_token/",
            "https://open.douyin.com/oauth/userinfo/",
            "user_info",
            "client_key",
            true
    );

    public DouyinService(RestClient.Builder restClientBuilder, ObjectMapper objectMapper) {
        super(restClientBuilder, objectMapper);
    }

    @Override
    protected OAuth2Provider provider() {
        return PROVIDER;
    }

    @Override
    protected Token exchangeToken(IdpContext idp, String code, String redirectUri) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("client_key", requireText(idp.clientId(), "抖音身份源未配置 Client Key。"));
        body.put("client_secret", requireText(idp.secret(), "抖音身份源未配置 Client Secret。"));
        body.put("code", code);
        body.put("grant_type", "authorization_code");
        body.put("redirect_uri", redirectUri);

        JsonNode response = postJson(tokenUrl(idp), body, null, "抖音 token 换取失败");
        JsonNode data = response.path("data");
        if (!data.isObject()) {
            data = response;
        }
        String accessToken = text(data, "access_token");
        String openId = text(data, "open_id");
        if (accessToken == null) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "抖音 token 换取失败：" + firstText(
                            text(data, "description"),
                            text(data, "message"),
                            "未返回 access_token"));
        }
        return new Token(accessToken, openId, response);
    }

    @Override
    protected OAuth2User fetchUser(IdpContext idp, Token token) {
        String openId = firstText(token.openId(), text(token.response(), "data.open_id"));
        String url = appendQuery(
                appendQuery(userinfoUrl(idp), "access_token", token.accessToken()),
                "open_id", openId);
        JsonNode response = getJson(
                url,
                headers -> headers.set("access-token", token.accessToken()),
                "抖音用户信息获取失败");
        JsonNode data = response.path("data");
        if (!data.isObject()) {
            data = response;
        }
        String subject = firstText(
                text(data, "open_id"),
                openId);
        if (subject == null) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "抖音未返回 open_id。");
        }
        String nickname = text(data, "nickname", "name");
        String city = text(data, "city");
        String province = text(data, "province");
        return new OAuth2User(
                subject,
                subject,
                subject,
                text(data, "union_id"),
                firstText(nickname, subject),
                firstText(nickname, subject),
                text(data, "avatar", "avatar_url", "avatar_larger"),
                text(data, "email"),
                text(data, "mobile"),
                joinNonBlank(" / ", province, city),
                raw(data)
        );
    }
}
