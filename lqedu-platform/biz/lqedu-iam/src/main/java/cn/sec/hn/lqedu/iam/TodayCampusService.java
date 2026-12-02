package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.AuthRole;
import cn.sec.hn.lqedu.common.dto.IdentityResponse;
import cn.sec.hn.lqedu.common.error.ApiException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

@Service
public class TodayCampusService implements IdpAuthenticator {
    private static final Logger log = LoggerFactory.getLogger(TodayCampusService.class);
    private static final String AUTHORIZE_URL = "https://api.campushoy.com/connect/oauth2/authorize";
    private static final String TOKEN_URL = "https://api.campushoy.com/connect/oauth2/token";
    private static final String BASIC_INFO_URL = "https://api.campushoy.com/user/basic_info";
    private static final String CAMPUS_USER_INFO_URL = "https://api.campushoy.com/user/campus/get_user_info";
    private static final String DEFAULT_SCOPES = "basic_info";
    private static final String PROVIDER = "today-campus";

    private final IamRepository repository;
    private final IdpResolver idpResolver;
    private final ExternalIdentityLoginService identityLoginService;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public TodayCampusService(
            IamRepository repository,
            IdpResolver idpResolver,
            ExternalIdentityLoginService identityLoginService,
            RestClient.Builder restClientBuilder,
            ObjectMapper objectMapper
    ) {
        this.repository = repository;
        this.idpResolver = idpResolver;
        this.identityLoginService = identityLoginService;
        this.restClient = restClientBuilder.build();
        this.objectMapper = objectMapper;
    }

    public TodayCampusConfigResponse getConfig() {
        return repository.findTodayCampusConfig()
                .map(this::toResponse)
                .orElse(new TodayCampusConfigResponse(false, null, null, false, DEFAULT_SCOPES, null));
    }

    public TodayCampusConfigResponse saveConfig(TodayCampusConfigRequest request) {
        String appSecret = clean(request.appSecret());
        if (appSecret == null || appSecret.contains("*")) {
            appSecret = repository.findTodayCampusConfig()
                    .map(TodayCampusConfigRecord::appSecret)
                    .orElse(null);
        }
        String scopes = firstText(request.scopes(), DEFAULT_SCOPES);
        TodayCampusConfigRecord saved = repository.saveTodayCampusConfig(request, appSecret, scopes);
        return toResponse(saved);
    }

    /**
     * 兼容旧入口：不再读取 appId，按唯一启用的今日校园组织身份源转发。
     */
    public TodayCampusAuthorizationResponse buildAuthorizationUrl(TodayCampusAuthorizationRequest request) {
        IdpContext idp = requireSingleActive();
        return new TodayCampusAuthorizationResponse(
                authorizationUrl(idp, request.redirectUri(), request.state()));
    }

    /**
     * 兼容旧入口：认证仍走新适配器，落库统一由 {@link ExternalIdentityLoginService} 完成。
     */
    public IdentityResponse loginWithCode(TodayCampusCallbackRequest request) {
        IdpContext idp = requireSingleActive();
        return identityLoginService.login(idp, authenticate(idp, request.code(), request.redirectUri()));
    }

    @Override
    public String type() {
        return "TODAY_CAMPUS";
    }

    @Override
    public String authorizationUrl(IdpContext idp, String redirectUri, String state) {
        String clientId = requireText(idp.clientId(), "今日校园身份源未配置 App Key。");
        String callback = callbackUrl(idp, redirectUri);
        StringBuilder url = new StringBuilder(configuredUrl(idp, "authorizeUrl", AUTHORIZE_URL))
                .append("?response_type=code")
                .append("&client_id=").append(encode(clientId))
                .append("&scope=").append(encode(scopes(idp)))
                .append("&redirect_uri=").append(encode(callback));

        String normalizedState = clean(state);
        if (normalizedState != null) {
            url.append("&state=").append(encode(normalizedState));
        }
        return url.toString();
    }

    @Override
    public AuthenticatedIdentity authenticate(IdpContext idp, String code, String redirectUri) {
        String authorizationCode = requireText(code, "今日校园授权码不能为空。");
        String callback = callbackUrl(idp, redirectUri);
        JsonNode token = exchangeToken(idp, authorizationCode, callback);
        String accessToken = requireText(token.path("access_token").asText(null), "今日校园未返回 access_token。");
        JsonNode basicInfo = fetchBasicInfo(idp, accessToken);
        JsonNode campusInfo = fetchCampusUserInfo(idp, accessToken);
        TodayCampusProfile profile = mergeProfile(basicInfo, campusInfo);

        String usernameSeed = firstText(
                profile.campusId(),
                profile.tenantCode() != null && profile.campusId() != null
                        ? profile.tenantCode() + "_" + profile.campusId() : null,
                profile.providerUserId(),
                profile.openId(),
                profile.externalSubjectId()
        );
        return new AuthenticatedIdentity(
                PROVIDER,
                profile.externalSubjectId(),
                profile.providerUserId(),
                profile.openId(),
                null,
                profile.tenantCode(),
                profile.campusId(),
                usernameSeed,
                profile.name(),
                null,
                profile.avatarUrl(),
                null,
                null,
                profile.departmentInfo(),
                profile.campusId(),
                profile.schoolName(),
                profile.departmentName(),
                profile.majorName(),
                profile.role(),
                profile.role() == AuthRole.teacher ? "今日校园（教师）" : "今日校园（学生）",
                objectMapper.convertValue(profile.rawProfile(), Map.class)
        );
    }

    private JsonNode exchangeToken(IdpContext idp, String code, String redirectUri) {
        String url = configuredUrl(idp, "tokenUrl", TOKEN_URL)
                + "?grant_type=authorization_code"
                + "&client_id=" + encode(requireText(idp.clientId(), "今日校园身份源未配置 App Key。"))
                + "&client_secret=" + encode(requireText(idp.secret(), "今日校园身份源未配置 App Secret。"))
                + "&code=" + encode(code)
                + "&redirect_uri=" + encode(redirectUri);
        JsonNode response = getJson(url, "今日校园 token 换取失败");
        if (response.path("access_token").asText(null) != null) {
            return response;
        }
        throw new ApiException(HttpStatus.BAD_GATEWAY, "今日校园 token 换取失败：" + todayCampusMessage(response));
    }

    private JsonNode fetchBasicInfo(IdpContext idp, String accessToken) {
        String url = configuredUrl(idp, "basicInfoUrl", BASIC_INFO_URL)
                + "?access_token=" + encode(accessToken);
        JsonNode response = getJson(url, "今日校园基础信息获取失败");
        if (response.path("errcode").asText(null) != null || response.path("errCode").asText(null) != null) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "今日校园基础信息获取失败：" + todayCampusMessage(response));
        }
        return response;
    }

    private JsonNode fetchCampusUserInfo(IdpContext idp, String accessToken) {
        String url = configuredUrl(idp, "campusUserInfoUrl", CAMPUS_USER_INFO_URL)
                + "?access_token=" + encode(accessToken);
        try {
            JsonNode response = getJson(url, "今日校园校内信息获取失败");
            if (response.path("errcode").asText(null) != null || response.path("errCode").asText(null) != null) {
                log.warn("Today Campus campus user info request failed: {}", todayCampusMessage(response));
                return objectMapper.createObjectNode();
            }
            return response;
        } catch (ApiException exception) {
            log.warn("Today Campus campus user info unavailable: {}", exception.getMessage());
            return objectMapper.createObjectNode();
        }
    }

    private JsonNode getJson(String url, String failurePrefix) {
        try {
            String responseBody = restClient.get()
                    .uri(URI.create(url))
                    .retrieve()
                    .body(String.class);
            return parseJson(responseBody, failurePrefix + "：空响应");
        } catch (RestClientResponseException exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, failurePrefix + "：" + todayCampusMessage(exception));
        } catch (RestClientException exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, failurePrefix + "，请稍后重试。");
        }
    }

    private TodayCampusProfile mergeProfile(JsonNode basicInfo, JsonNode campusInfo) {
        String campusUserId = firstText(campusInfo.path("campus_user_id").asText(null), basicInfo.path("openid").asText(null));
        String campusId = clean(campusInfo.path("campus_id").asText(null));
        String openId = firstText(basicInfo.path("openid").asText(null), campusUserId);
        String tenantCode = clean(campusInfo.path("tenant_code").asText(null));
        String name = firstText(campusInfo.path("user_name").asText(null), basicInfo.path("nickname").asText(null), campusId, openId);
        String avatarUrl = firstText(campusInfo.path("user_avatar").asText(null), basicInfo.path("user_avatar").asText(null));
        String userType = clean(campusInfo.path("user_type").asText(null));
        AuthRole role = "2".equals(userType) ? AuthRole.teacher : AuthRole.student;
        String externalSubjectId = requireText(firstText(
                campusUserId,
                openId,
                tenantCode != null && campusId != null ? tenantCode + ":" + campusId : null
        ), "今日校园用户唯一编号为空。");

        String departmentName = clean(campusInfo.path("user_depart").asText(null));
        String majorName = clean(campusInfo.path("user_major").asText(null));
        String schoolName = clean(campusInfo.path("tenant_name").asText(null));
        String departmentInfo = joinNonBlank(" / ",
                departmentName,
                majorName,
                label("年级", campusInfo.path("user_grade").asText(null)),
                label("班级", campusInfo.path("user_class").asText(null))
        );

        ObjectNode rawProfile = objectMapper.createObjectNode();
        rawProfile.set("basicInfo", basicInfo);
        rawProfile.set("campusInfo", campusInfo);
        rawProfile.put("defaultRole", role.name());

        return new TodayCampusProfile(
                externalSubjectId,
                campusUserId,
                openId,
                tenantCode,
                campusId,
                name,
                avatarUrl,
                schoolName,
                departmentName,
                majorName,
                departmentInfo,
                role,
                rawProfile
        );
    }

    private IdpContext requireSingleActive() {
        List<IdpContext> idps = idpResolver.listActive().stream()
                .filter(idp -> type().equalsIgnoreCase(idp.type()))
                .toList();
        if (idps.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "今日校园登录尚未配置或未启用。");
        }
        if (idps.size() > 1) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "存在多个今日校园组织身份源，请先选择所属组织。");
        }
        return idps.get(0);
    }

    private String callbackUrl(IdpContext idp, String requestedRedirectUri) {
        String callback = firstText(
                requestedRedirectUri,
                idp.configText("redirectUri"),
                idp.configText("redirect_uri")
        );
        if (callback == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "今日校园登录回调地址未配置。");
        }
        return callback;
    }

    private String scopes(IdpContext idp) {
        return firstText(idp.configText("scopes"), DEFAULT_SCOPES);
    }

    private String configuredUrl(IdpContext idp, String key, String fallback) {
        return firstText(idp.configText(key), fallback);
    }

    private TodayCampusConfigResponse toResponse(TodayCampusConfigRecord record) {
        return new TodayCampusConfigResponse(
                record.enabled(),
                record.appId(),
                maskSecret(record.appSecret()),
                record.appId() != null && record.appSecret() != null,
                firstText(record.scopes(), DEFAULT_SCOPES),
                record.redirectUri()
        );
    }

    private JsonNode parseJson(String body, String emptyMessage) {
        if (body == null || body.isBlank()) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, emptyMessage);
        }
        try {
            return objectMapper.readTree(body);
        } catch (Exception exception) {
            log.warn("Today Campus API returned non-JSON response: {}", body);
            throw new ApiException(HttpStatus.BAD_GATEWAY, "今日校园接口返回格式异常，请稍后重试。");
        }
    }

    private String todayCampusMessage(RestClientResponseException exception) {
        String responseBody = exception.getResponseBodyAsString(StandardCharsets.UTF_8);
        if (responseBody == null || responseBody.isBlank()) {
            return exception.getStatusCode() + " " + exception.getStatusText();
        }
        try {
            return todayCampusMessage(objectMapper.readTree(responseBody));
        } catch (Exception ignored) {
            return responseBody;
        }
    }

    private static String todayCampusMessage(JsonNode node) {
        if (node == null) {
            return "空响应";
        }
        return firstText(
                node.path("errmsg").asText(null),
                node.path("errMsg").asText(null),
                node.path("error_description").asText(null),
                node.toString()
        );
    }

    private static String maskSecret(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (value.length() <= 8) {
            return "****";
        }
        return value.substring(0, 4) + "*******" + value.substring(value.length() - 4);
    }

    private static String requireText(String value, String message) {
        String text = clean(value);
        if (text == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
        return text;
    }

    private static String firstText(String... values) {
        for (String value : values) {
            String text = clean(value);
            if (text != null) {
                return text;
            }
        }
        return null;
    }

    private static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static String label(String label, String value) {
        String text = clean(value);
        return text == null ? null : label + ":" + text;
    }

    private static String joinNonBlank(String delimiter, String... values) {
        StringBuilder builder = new StringBuilder();
        for (String value : values) {
            String text = clean(value);
            if (text == null) {
                continue;
            }
            if (!builder.isEmpty()) {
                builder.append(delimiter);
            }
            builder.append(text);
        }
        return builder.isEmpty() ? null : builder.toString();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private record TodayCampusProfile(
            String externalSubjectId,
            String providerUserId,
            String openId,
            String tenantCode,
            String campusId,
            String name,
            String avatarUrl,
            String schoolName,
            String departmentName,
            String majorName,
            String departmentInfo,
            AuthRole role,
            JsonNode rawProfile
    ) {
    }
}