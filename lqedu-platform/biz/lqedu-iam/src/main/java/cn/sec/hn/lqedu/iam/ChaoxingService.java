package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.AuthRole;
import cn.sec.hn.lqedu.common.error.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 超星学习通开放平台 OAuth 2.0 授权登录适配器。
 *
 * <p>严格对齐超星开放平台文档（auth.open.chaoxing.com）与接入 Demo：
 * 1) 授权地址使用 {@code appid}、{@code redirect_uri}、{@code response_type=code}、{@code scope}、{@code state}（默认单位 fid）；
 * 2) Token 换取使用 POST {@code /sns/oauth2/access_token/v1.0?appid=&secret=&code=&grant_type=authorization_code}；
 * 3) 用户信息自动兼容带角色接口（{@code getUserByTokenNew} / {@code getUserByTokenFormMooc}）
 *    与无角色接口（{@code getUserinfoByToken} / {@code getUserinfoByTokenV2}）；
 * 4) 同时支持刷新网页授权 {@code refresh_token} 及获取基础支持 {@code openInter/getAccessToken}。</p>
 */
@Service
public class ChaoxingService extends AbstractOAuth2IdpService {

    public static final String DEFAULT_AUTHORIZATION_URL =
            "https://auth.chaoxing.com/connect/oauth2/authorize";
    public static final String DEFAULT_TOKEN_URL =
            "https://auth.chaoxing.com/sns/oauth2/access_token/v1.0";
    public static final String DEFAULT_REFRESH_TOKEN_URL =
            "https://auth.chaoxing.com/sns/oauth2/refresh_token/v1.0";
    public static final String DEFAULT_USERINFO_URL =
            "https://v1.chaoxing.com/backSchool/user/getUserByTokenNew";
    public static final String DEFAULT_BASIC_TOKEN_URL =
            "https://v1.chaoxing.com/openInter/getAccessToken";

    public record BasicAccessToken(String accessToken, String expireTime) {
    }

    public record RefreshedToken(String accessToken, String expiresTime, String refreshToken,
                                 String openId, String scope) {
    }

    private static final OAuth2Provider PROVIDER = new OAuth2Provider(
            "CHAOXING",
            "chaoxing",
            "学习通",
            DEFAULT_AUTHORIZATION_URL,
            DEFAULT_TOKEN_URL,
            DEFAULT_USERINFO_URL,
            "snsapi_base",
            "appid",
            true
    );

    public ChaoxingService(RestClient.Builder restClientBuilder, ObjectMapper objectMapper) {
        super(restClientBuilder, objectMapper);
    }

    @Override
    protected OAuth2Provider provider() {
        return PROVIDER;
    }

    @Override
    public String authorizationUrl(IdpContext idp, String redirectUri, String state) {
        String effectiveState = firstText(state, idp.configText("fid"), "chaoxing");
        return super.authorizationUrl(idp, redirectUri, effectiveState);
    }

    @Override
    public AuthenticatedIdentity authenticate(
            IdpContext idp, String code, String redirectUri, String state) {
        String authorizationCode = requireText(code, "学习通授权码 code 不能为空。");
        Token token = exchangeToken(idp, authorizationCode, redirectUri);
        ResolvedChaoxingUser resolved = fetchChaoxingUser(idp, token, state);
        OAuth2User user = resolved.user();
        String subject = requireText(user.subject(), "学习通未返回用户唯一标识。");
        String username = firstText(user.username(), user.providerUserId(), subject);
        String displayName = firstText(user.displayName(), username, subject);

        return new AuthenticatedIdentity(
                PROVIDER.provider(),
                subject,
                firstText(user.providerUserId(), subject),
                user.openId(),
                user.unionId(),
                idp.organizationCode(),
                null,
                username,
                displayName,
                null,
                user.avatarUrl(),
                user.mobile(),
                user.email(),
                user.departmentInfo(),
                null,
                null,
                null,
                null,
                resolved.role(),
                PROVIDER.label(),
                user.raw() == null ? Map.of() : user.raw()
        );
    }

    @Override
    public AuthenticatedIdentity authenticate(IdpContext idp, String code, String redirectUri) {
        return authenticate(idp, code, redirectUri, null);
    }

    @Override
    protected Token exchangeToken(IdpContext idp, String code, String redirectUri) {
        String appId = requireText(idp.clientId(), "学习通身份源未配置 APPID。");
        String appKey = requireText(idp.secret(), "学习通身份源未配置 APPKEY。");

        String url = tokenUrl(idp);
        url = appendQuery(url, "appid", appId);
        url = appendQuery(url, "secret", appKey);
        url = appendQuery(url, "code", code);
        url = appendQuery(url, "grant_type", "authorization_code");

        JsonNode response = postQueryOnly(url, "学习通 access_token 换取失败");
        String accessToken = text(response, "access_token");
        if (accessToken == null) {
            String errCode = text(response, "code", "errcode");
            String errMsg = firstText(text(response, "msg", "errmsg", "message"), "未返回 access_token");
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "学习通 access_token 换取失败" + (errCode == null ? "" : "（" + errCode + "）") + "：" + errMsg);
        }
        String openId = text(response, "openid", "open_id");
        return new Token(accessToken, openId, response);
    }

    @Override
    protected OAuth2User fetchUser(IdpContext idp, Token token) {
        return fetchChaoxingUser(idp, token, null).user();
    }

    /**
     * 刷新网页授权 access_token（对齐文档 /sns/oauth2/refresh_token/v1.0）。
     */
    public RefreshedToken refreshAccessToken(IdpContext idp, String refreshToken) {
        String appId = requireText(idp.clientId(), "学习通身份源未配置 APPID。");
        String token = requireText(refreshToken, "refresh_token 不能为空。");
        String url = firstText(idp.configText("refreshTokenUrl"), DEFAULT_REFRESH_TOKEN_URL);
        url = appendQuery(url, "appid", appId);
        url = appendQuery(url, "grant_type", "refresh_token");
        url = appendQuery(url, "refresh_token", token);

        JsonNode response = postQueryOnly(url, "学习通刷新 access_token 失败");
        String accessToken = text(response, "access_token");
        if (accessToken == null) {
            String errCode = text(response, "errcode", "code");
            String errMsg = firstText(text(response, "errmsg", "msg"), "未返回 access_token");
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "学习通刷新 access_token 失败" + (errCode == null ? "" : "（" + errCode + "）") + "：" + errMsg);
        }
        return new RefreshedToken(
                accessToken,
                text(response, "expires_time"),
                text(response, "refresh_token"),
                text(response, "openid"),
                text(response, "scope")
        );
    }

    /**
     * 获取基础支持授权认证凭证 token（对齐文档 /openInter/getAccessToken?appid=&appkey=）。
     */
    public BasicAccessToken fetchBasicAccessToken(IdpContext idp) {
        String appId = requireText(idp.clientId(), "学习通身份源未配置 APPID。");
        String appKey = requireText(idp.secret(), "学习通身份源未配置 APPKEY。");
        String url = firstText(idp.configText("basicTokenUrl"), DEFAULT_BASIC_TOKEN_URL);
        url = appendQuery(url, "appid", appId);
        url = appendQuery(url, "appkey", appKey);

        JsonNode response = postQueryOnly(url, "学习通基础 access_token 获取失败");
        if (!response.path("status").asBoolean(false)) {
            String err = firstText(text(response, "data", "msg", "message"), "返回状态失败");
            throw new ApiException(HttpStatus.BAD_GATEWAY, "学习通基础 access_token 获取失败：" + err);
        }
        JsonNode data = response.path("data");
        String accessToken = text(data, "access_token");
        if (accessToken == null) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "学习通基础 access_token 获取失败：未返回 access_token");
        }
        return new BasicAccessToken(accessToken, text(data, "expire_time", "expires_time"));
    }

    private record ResolvedChaoxingUser(OAuth2User user, AuthRole role) {
    }

    private ResolvedChaoxingUser fetchChaoxingUser(IdpContext idp, Token token, String callbackState) {
        String openId = firstText(token.openId(), text(token.response(), "openid"));
        String expiresTime = text(token.response(), "expires_time", "expireTime");
        String scope = firstText(text(token.response(), "scope"), scopes(idp));
        String effectiveState = firstText(callbackState, idp.configText("fid"), "chaoxing");
        String baseUrl = userinfoUrl(idp);

        if (isPassportUserInfoUrl(baseUrl)) {
            return fetchPassportUser(idp, baseUrl, token.accessToken(), openId, expiresTime, effectiveState, scope);
        }
        return fetchBackSchoolUser(idp, baseUrl, token.accessToken(), openId, expiresTime, effectiveState);
    }

    /**
     * 带角色的用户信息接口（getUserByTokenNew / getUserByTokenFormMooc，与 TestController Demo 一致）。
     */
    private ResolvedChaoxingUser fetchBackSchoolUser(
            IdpContext idp,
            String baseUrl,
            String accessToken,
            String openId,
            String expiresTime,
            String state
    ) {
        String url = appendQuery(baseUrl, "access_token", accessToken);
        url = appendQuery(url, "openid", openId);
        url = appendQuery(url, "state", state);
        url = appendQuery(url, "expires_time", expiresTime);

        JsonNode response = postQueryOnly(url, "学习通用户信息获取失败");
        if (!response.path("status").asBoolean(false)) {
            String msg = firstText(text(response, "msg", "message"), "status=false");
            throw new ApiException(HttpStatus.BAD_GATEWAY, "学习通用户信息获取失败：" + msg);
        }
        JsonNode userInfo = response.path("userInfo");
        if (!userInfo.isObject()) {
            userInfo = response;
        }
        String uid = firstText(text(userInfo, "uid"), openId);
        if (uid == null) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "学习通未返回用户 uid/openid。");
        }
        String loginName = firstText(text(userInfo, "name", "uname"), uid);
        String displayName = firstText(text(userInfo, "displayName", "realname", "nickname"), loginName);
        String orgName = text(userInfo, "orgName", "schoolname");
        String fid = text(userInfo, "fid", "schoolid");
        AuthRole resolvedRole = resolveChaoxingRole(idp, userInfo.path("role"));

        OAuth2User user = new OAuth2User(
                uid,
                uid,
                firstText(openId, uid),
                null,
                loginName,
                displayName,
                text(userInfo, "avatar", "headPic"),
                text(userInfo, "email"),
                text(userInfo, "phone", "mobile"),
                joinNonBlank(" / ", orgName, fid == null ? null : "FID:" + fid),
                raw(userInfo)
        );
        return new ResolvedChaoxingUser(user, resolvedRole);
    }

    /**
     * 无角色用户信息接口（passport2-api getUserinfoByToken / getUserinfoByTokenV2）。
     */
    private ResolvedChaoxingUser fetchPassportUser(
            IdpContext idp,
            String baseUrl,
            String accessToken,
            String openId,
            String expiresTime,
            String state,
            String scope
    ) {
        String url = appendQuery(baseUrl, "uid", openId);
        url = appendQuery(url, "access_token", accessToken);
        url = appendQuery(url, "appid", idp.clientId());
        url = appendQuery(url, "expireTime", expiresTime);
        url = appendQuery(url, "state", state);
        if (baseUrl.toLowerCase(Locale.ROOT).contains("v2")) {
            url = appendQuery(url, "scope", scope);
        }

        JsonNode response = postQueryOnly(url, "学习通用户信息获取失败");
        if (response.path("result").asInt(0) != 1) {
            String msg = firstText(text(response, "mes", "msg", "message"), "result!=1");
            throw new ApiException(HttpStatus.BAD_GATEWAY, "学习通用户信息获取失败：" + msg);
        }
        String uid = firstText(text(response, "uid"), openId);
        if (uid == null) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "学习通未返回用户 uid。");
        }
        String username = firstText(text(response, "studentcode", "uname"), uid);
        String displayName = firstText(text(response, "realname", "nickname", "uname"), username);
        String schoolName = text(response, "schoolname", "lastschoolname");

        OAuth2User user = new OAuth2User(
                uid,
                uid,
                firstText(openId, uid),
                null,
                username,
                displayName,
                text(response, "avatar"),
                text(response, "email"),
                text(response, "phone"),
                schoolName,
                raw(response)
        );
        return new ResolvedChaoxingUser(user, role(idp));
    }

    private boolean isPassportUserInfoUrl(String url) {
        if (url == null) {
            return false;
        }
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.contains("getuserinfobytoken") || lower.contains("passport2-api.chaoxing.com");
    }

    private AuthRole resolveChaoxingRole(IdpContext idp, JsonNode rolesNode) {
        if (rolesNode != null && rolesNode.isArray() && !rolesNode.isEmpty()) {
            List<String> names = new ArrayList<>();
            for (JsonNode item : rolesNode) {
                String name = text(item, "roleName", "name");
                if (name != null) {
                    names.add(name);
                }
            }
            for (String name : names) {
                if (name.contains("管理") || name.toLowerCase(Locale.ROOT).contains("admin")) {
                    return AuthRole.admin;
                }
            }
            for (String name : names) {
                if (name.contains("教") || name.contains("师")
                        || name.toLowerCase(Locale.ROOT).contains("teacher")) {
                    return AuthRole.teacher;
                }
            }
            for (String name : names) {
                if (name.contains("学") || name.toLowerCase(Locale.ROOT).contains("student")) {
                    return AuthRole.student;
                }
            }
        }
        return role(idp);
    }

    private JsonNode postQueryOnly(String url, String action) {
        try {
            String body = restClient.post().uri(URI.create(url)).retrieve().body(String.class);
            return parseJson(body, action);
        } catch (RestClientResponseException exception) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    action + "：HTTP " + exception.getStatusCode().value());
        } catch (RestClientException exception) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY, action + "：服务连接失败，请稍后重试。");
        }
    }
}
