package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.AuthRole;

import cn.sec.hn.lqedu.common.dto.IdentityResponse;

import cn.sec.hn.lqedu.common.error.ApiException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Service
public class TodayCampusService {
    private static final Logger log = LoggerFactory.getLogger(TodayCampusService.class);
    private static final String AUTHORIZE_URL = "https://api.campushoy.com/connect/oauth2/authorize";
    private static final String TOKEN_URL = "https://api.campushoy.com/connect/oauth2/token";
    private static final String BASIC_INFO_URL = "https://api.campushoy.com/user/basic_info";
    private static final String CAMPUS_USER_INFO_URL = "https://api.campushoy.com/user/campus/get_user_info";
    private static final String DEFAULT_SCOPES = "basic_info";

    private final IamRepository repository;
    private final IamService iamService;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public TodayCampusService(
            IamRepository repository,
            IamService iamService,
            RestClient.Builder restClientBuilder,
            ObjectMapper objectMapper
    ) {
        this.repository = repository;
        this.iamService = iamService;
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

    public TodayCampusAuthorizationResponse buildAuthorizationUrl(TodayCampusAuthorizationRequest request) {
        TodayCampusConfigRecord config = requireEnabledConfig();
        String redirectUri = firstText(request.redirectUri(), config.redirectUri());
        if (redirectUri == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "今日校园登录回调地址未配置。");
        }

        StringBuilder url = new StringBuilder(AUTHORIZE_URL)
                .append("?response_type=code")
                .append("&client_id=").append(encode(config.appId()))
                .append("&scope=").append(encode(firstText(config.scopes(), DEFAULT_SCOPES)))
                .append("&redirect_uri=").append(encode(redirectUri));

        String state = clean(request.state());
        if (state != null) {
            url.append("&state=").append(encode(state));
        }
        return new TodayCampusAuthorizationResponse(url.toString());
    }

    @Transactional
    public IdentityResponse loginWithCode(TodayCampusCallbackRequest request) {
        String code = requireText(request.code(), "今日校园授权码不能为空。");
        TodayCampusConfigRecord config = requireEnabledConfig();
        String redirectUri = firstText(request.redirectUri(), config.redirectUri());
        if (redirectUri == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "今日校园登录回调地址未配置。");
        }

        JsonNode token = exchangeToken(config, code, redirectUri);
        String accessToken = requireText(token.path("access_token").asText(null), "今日校园未返回 access_token。");
        JsonNode basicInfo = fetchBasicInfo(accessToken);
        JsonNode campusInfo = fetchCampusUserInfo(accessToken);
        TodayCampusProfile profile = mergeProfile(basicInfo, campusInfo);

        try {
            UserRecord user = repository.findUserByExternalIdentity(
                            "today-campus",
                            profile.externalSubjectId(),
                            profile.providerUserId(),
                            profile.openId(),
                            null
                    )
                    .orElseGet(() -> repository.createUser(
                            buildUsername(profile),
                            null,
                            null,
                            null,
                            profile.name(),
                            null,
                            profile.avatarUrl(),
                            null,
                            null,
                            profile.departmentInfo()
                    ));

            if ("FROZEN".equals(user.status())) {
                throw new ApiException(HttpStatus.LOCKED, "账号已被冻结，请联系管理员。");
            }
            if (!"ACTIVE".equals(user.status())) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "账号状态不可用。");
            }

            user = repository.updateUserProfile(
                    user.id(),
                    profile.name(),
                    null,
                    profile.avatarUrl(),
                    null,
                    null,
                    profile.departmentInfo()
            );
            repository.ensureRole(user.id(), profile.role());
            UUID externalIdentityId = repository.upsertExternalIdentity(
                    user.id(),
                    "today-campus",
                    profile.externalSubjectId(),
                    profile.providerUserId(),
                    profile.openId(),
                    null,
                    profile.tenantCode(),
                    profile.campusId(),
                    profile.role() == AuthRole.teacher ? "今日校园（教师）" : "今日校园（学生）",
                    toJson(profile.rawProfile())
            );
            repository.upsertExternalIdentityProfile(
                    user.id(),
                    externalIdentityId,
                    profile.campusId(),
                    profile.schoolName(),
                    profile.departmentName(),
                    profile.majorName()
            );

            return iamService.toIdentity(user);
        } catch (ApiException exception) {
            throw exception;
        } catch (DataAccessException exception) {
            log.error("Today Campus identity persistence failed", exception);
            throw new ApiException(HttpStatus.CONFLICT, "今日校园身份写入失败，请检查是否存在重复或已解绑的今日校园身份。");
        } catch (RuntimeException exception) {
            log.error("Today Campus login processing failed", exception);
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "今日校园登录处理失败：" + exception.getClass().getSimpleName());
        }
    }

    private JsonNode exchangeToken(TodayCampusConfigRecord config, String code, String redirectUri) {
        String url = TOKEN_URL
                + "?grant_type=authorization_code"
                + "&client_id=" + encode(config.appId())
                + "&client_secret=" + encode(config.appSecret())
                + "&code=" + encode(code)
                + "&redirect_uri=" + encode(redirectUri);
        JsonNode response = getJson(url, "今日校园 token 换取失败");
        if (response.path("access_token").asText(null) != null) {
            return response;
        }
        throw new ApiException(HttpStatus.BAD_GATEWAY, "今日校园 token 换取失败：" + todayCampusMessage(response));
    }

    private JsonNode fetchBasicInfo(String accessToken) {
        String url = BASIC_INFO_URL + "?access_token=" + encode(accessToken);
        JsonNode response = getJson(url, "今日校园基础信息获取失败");
        if (response.path("errcode").asText(null) != null || response.path("errCode").asText(null) != null) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "今日校园基础信息获取失败：" + todayCampusMessage(response));
        }
        return response;
    }

    private JsonNode fetchCampusUserInfo(String accessToken) {
        String url = CAMPUS_USER_INFO_URL + "?access_token=" + encode(accessToken);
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
                    .uri(url)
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

    private String buildUsername(TodayCampusProfile profile) {
        String suffix = firstText(
                profile.tenantCode() != null && profile.campusId() != null ? profile.tenantCode() + "_" + profile.campusId() : null,
                profile.campusId(),
                profile.providerUserId(),
                profile.openId(),
                profile.externalSubjectId()
        );
        String normalized = suffix.replaceAll("[^A-Za-z0-9_-]", "_");
        if (normalized.length() > 100) {
            normalized = normalized.substring(0, 100);
        }
        return "today_" + normalized;
    }

    private TodayCampusConfigRecord requireEnabledConfig() {
        TodayCampusConfigRecord config = repository.findTodayCampusConfig()
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "今日校园登录尚未配置。"));
        if (!config.enabled() || config.appId() == null || config.appSecret() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "今日校园登录尚未启用或 App Key/App Secret 未配置。");
        }
        return config;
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

    private String toJson(JsonNode node) {
        try {
            return objectMapper.writeValueAsString(node);
        } catch (Exception ignored) {
            return "{}";
        }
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
