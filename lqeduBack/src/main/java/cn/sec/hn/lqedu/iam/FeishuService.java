package cn.sec.hn.lqedu.iam;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.dao.DataAccessException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;


import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class FeishuService {
    private static final Logger log = LoggerFactory.getLogger(FeishuService.class);
    private static final String AUTHORIZE_URL = "https://accounts.feishu.cn/open-apis/authen/v1/authorize";
    private static final String TOKEN_URL = "https://accounts.feishu.cn/oauth/v3/token";
    private static final String USER_INFO_URL = "https://open.feishu.cn/open-apis/authen/v1/user_info";
    private static final String CONTACT_USER_URL = "https://open.feishu.cn/open-apis/contact/v3/users/";
    private static final String DEFAULT_SCOPES = "contact:user.base:readonly contact:user.email:readonly contact:user.phone:readonly contact:user.employee:readonly contact:user.department:readonly";

    private final IamRepository repository;
    private final IamService iamService;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public FeishuService(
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

    public FeishuConfigResponse getConfig() {
        return repository.findFeishuConfig()
                .map(this::toResponse)
                .orElse(new FeishuConfigResponse(false, null, null, false, DEFAULT_SCOPES, null));
    }

    public FeishuConfigResponse saveConfig(FeishuConfigRequest request) {
        String appSecret = clean(request.appSecret());
        if (appSecret == null || appSecret.contains("*")) {
            appSecret = repository.findFeishuConfig()
                    .map(FeishuConfigRecord::appSecret)
                    .orElse(null);
        }
        FeishuConfigRecord saved = repository.saveFeishuConfig(request, appSecret, DEFAULT_SCOPES);
        return toResponse(saved);
    }

    public FeishuAuthorizationResponse buildAuthorizationUrl(FeishuAuthorizationRequest request) {
        FeishuConfigRecord config = requireEnabledConfig();
        String redirectUri = firstText(request.redirectUri(), config.redirectUri());

        if (redirectUri == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "飞书登录回调地址未配置。");
        }

        StringBuilder url = new StringBuilder(AUTHORIZE_URL)
                .append("?client_id=").append(encode(config.appId()))
                .append("&response_type=code")
                .append("&redirect_uri=").append(encode(redirectUri))
                .append("&scope=").append(encode(DEFAULT_SCOPES));

        String state = clean(request.state());
        if (state != null) {
            url.append("&state=").append(encode(state));
        }

        return new FeishuAuthorizationResponse(url.toString());
    }

    @Transactional
    public IdentityResponse loginWithCode(FeishuCallbackRequest request) {
        String code = requireText(request.code(), "飞书授权码不能为空。");
        FeishuConfigRecord config = requireEnabledConfig();
        String redirectUri = firstText(request.redirectUri(), config.redirectUri());

        JsonNode token = exchangeToken(config, code, redirectUri);
        String accessToken = requireText(
                firstText(jsonText(token, "access_token"), jsonText(token, "user_access_token")),
                "飞书未返回 user_access_token。"
        );
        JsonNode userInfo = fetchUserInfo(accessToken);
        JsonNode contactUser = fetchContactUser(accessToken, userInfo.path("open_id").asText(null));

        try {
            FeishuProfile profile = mergeProfile(userInfo, contactUser);
            UserRecord user = repository.findUserByExternalIdentity(
                            "feishu",
                            profile.openId(),
                            profile.userId(),
                            profile.openId(),
                            profile.unionId()
                    )
                    .or(() -> repository.findUserByFeishuOpenId(profile.openId()))
                    .orElseGet(() -> repository.createUser(
                            buildFeishuUsername(profile),
                            null,
                            null,
                            null,
                            profile.name(),
                            profile.enName(),
                            profile.avatarUrl(),
                            profile.mobile(),
                            profile.email(),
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
                    profile.enName(),
                    profile.avatarUrl(),
                    profile.mobile(),
                    profile.email(),
                    profile.departmentInfo()
            );
            repository.ensureRole(user.id(), AuthRole.student);
            repository.upsertFeishuIdentity(
                    user.id(),
                    profile.openId(),
                    profile.unionId(),
                    profile.userId(),
                    profile.tenantKey(),
                    profile.employeeNo(),
                    toJson(profile.rawProfile())
            );
            repository.upsertExternalIdentity(
                    user.id(),
                    "feishu",
                    profile.openId(),
                    profile.userId(),
                    profile.openId(),
                    profile.unionId(),
                    profile.tenantKey(),
                    profile.employeeNo(),
                    "飞书",
                    toJson(profile.rawProfile())
            );

            return iamService.toIdentity(user);
        } catch (ApiException exception) {
            throw exception;
        } catch (DataAccessException exception) {
            log.error("Feishu identity persistence failed", exception);
            throw new ApiException(HttpStatus.CONFLICT, "飞书身份写入失败，请检查是否存在重复或已解绑的飞书身份。");
        } catch (RuntimeException exception) {
            log.error("Feishu login processing failed", exception);
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "飞书登录处理失败：" + exception.getClass().getSimpleName());
        }
    }

    private JsonNode exchangeToken(FeishuConfigRecord config, String code, String redirectUri) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("grant_type", "authorization_code");
        body.put("client_id", config.appId());
        body.put("client_secret", config.appSecret());
        body.put("code", code);
        if (redirectUri != null) {
            body.put("redirect_uri", redirectUri);
        }

        JsonNode response;
        try {
            String responseBody = restClient.post()
                    .uri(TOKEN_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            response = parseFeishuJson(responseBody, "飞书 token 换取失败：空响应");
        } catch (RestClientResponseException exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "飞书 token 换取失败：" + feishuMessage(exception));
        } catch (RestClientException exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "飞书 token 服务连接失败，请稍后重试。");
        }

        if (response == null) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "飞书 token 换取失败：空响应");
        }
        if (firstText(jsonText(response, "access_token"), jsonText(response, "user_access_token")) != null) {
            return response;
        }
        if (response.path("code").asInt(0) != 0) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "飞书 token 换取失败：" + feishuMessage(response));
        }
        return response;
    }

    private JsonNode fetchUserInfo(String accessToken) {
        JsonNode response;
        try {
            String responseBody = restClient.get()
                    .uri(USER_INFO_URL)
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .retrieve()
                    .body(String.class);
            response = parseFeishuJson(responseBody, "飞书用户信息获取失败：空响应");
        } catch (RestClientResponseException exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "飞书用户信息获取失败：" + feishuMessage(exception));
        } catch (RestClientException exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "飞书用户信息服务连接失败，请稍后重试。");
        }

        if (response == null || response.path("code").asInt(-1) != 0) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "飞书用户信息获取失败：" + feishuMessage(response));
        }
        return response.path("data");
    }

    private JsonNode fetchContactUser(String accessToken, String openId) {
        if (openId == null || openId.isBlank()) {
            return objectMapper.createObjectNode();
        }

        try {
            String responseBody = restClient.get()
                    .uri(CONTACT_USER_URL + encodePath(openId) + "?user_id_type=open_id&department_id_type=open_department_id")
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .retrieve()
                    .body(String.class);
            JsonNode response = parseFeishuJson(responseBody, "飞书通讯录用户信息获取失败：空响应");

            if (response != null && response.path("code").asInt(-1) == 0) {
                return response.path("data").path("user");
            }
        } catch (RuntimeException ignored) {
            return objectMapper.createObjectNode();
        }
        return objectMapper.createObjectNode();
    }

    private FeishuProfile mergeProfile(JsonNode userInfo, JsonNode contactUser) {
        String name = firstText(contactUser.path("name").asText(null), userInfo.path("name").asText(null));
        String enName = firstText(contactUser.path("en_name").asText(null), userInfo.path("en_name").asText(null));
        String avatar = firstText(
                contactUser.path("avatar").path("avatar_240").asText(null),
                contactUser.path("avatar").path("avatar_72").asText(null),
                userInfo.path("avatar_middle").asText(null),
                userInfo.path("avatar_url").asText(null)
        );
        String mobile = firstText(contactUser.path("mobile").asText(null), userInfo.path("mobile").asText(null));
        String email = firstText(
                contactUser.path("email").asText(null),
                contactUser.path("enterprise_email").asText(null),
                userInfo.path("email").asText(null),
                userInfo.path("enterprise_email").asText(null)
        );
        String departmentInfo = departmentInfo(contactUser);

        return new FeishuProfile(
                requireText(userInfo.path("open_id").asText(null), "飞书 open_id 为空。"),
                userInfo.path("union_id").asText(null),
                firstText(contactUser.path("user_id").asText(null), userInfo.path("user_id").asText(null)),
                userInfo.path("tenant_key").asText(null),
                firstText(contactUser.path("employee_no").asText(null), userInfo.path("employee_no").asText(null)),
                name,
                enName,
                avatar,
                mobile,
                email,
                departmentInfo,
                contactUser.isMissingNode() || contactUser.isEmpty() ? userInfo : contactUser
        );
    }

    private String departmentInfo(JsonNode contactUser) {
        JsonNode path = contactUser.path("department_path");
        if (path.isArray() && !path.isEmpty()) {
            StringBuilder builder = new StringBuilder();
            for (JsonNode department : path) {
                String name = firstText(
                        department.path("department_name").path("i18n_name").path("zh_cn").asText(null),
                        department.path("department_name").path("name").asText(null)
                );
                if (name != null) {
                    if (!builder.isEmpty()) {
                        builder.append(" / ");
                    }
                    builder.append(name);
                }
            }
            if (!builder.isEmpty()) {
                return builder.toString();
            }
        }
        JsonNode ids = contactUser.path("department_ids");
        return ids.isArray() && !ids.isEmpty() ? ids.toString() : null;
    }

    private String buildFeishuUsername(FeishuProfile profile) {
        String suffix = firstText(profile.employeeNo(), profile.userId(), profile.openId());
        return "feishu_" + suffix;
    }

    private FeishuConfigRecord requireEnabledConfig() {
        FeishuConfigRecord config = repository.findFeishuConfig()
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "飞书登录尚未配置。"));
        if (!config.enabled() || config.appId() == null || config.appSecret() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "飞书登录尚未启用或 App ID/App Secret 未配置。");
        }
        return config;
    }

    private FeishuConfigResponse toResponse(FeishuConfigRecord record) {
        return new FeishuConfigResponse(
                record.enabled(),
                record.appId(),
                maskSecret(record.appSecret()),
                record.appId() != null && record.appSecret() != null,
                DEFAULT_SCOPES,
                record.redirectUri()
        );
    }

    private String maskSecret(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (value.length() <= 8) {
            return "****";
        }
        return value.substring(0, 4) + "*******" + value.substring(value.length() - 4);
    }

    private String toJson(JsonNode node) {
        try {
            return objectMapper.writeValueAsString(node);
        } catch (Exception ignored) {
            return "{}";
        }
    }

    private JsonNode parseFeishuJson(String body, String emptyMessage) {
        if (body == null || body.isBlank()) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, emptyMessage);
        }
        try {
            return objectMapper.readTree(body);
        } catch (Exception exception) {
            log.warn("Feishu API returned non-JSON response: {}", body);
            throw new ApiException(HttpStatus.BAD_GATEWAY, "飞书接口返回格式异常，请稍后重试。");
        }
    }

    private static String feishuMessage(JsonNode node) {
        if (node == null) {
            return "空响应";
        }
        return firstText(node.path("msg").asText(null), node.path("error_description").asText(null), node.toString());
    }

    private String feishuMessage(RestClientResponseException exception) {
        String responseBody = exception.getResponseBodyAsString(StandardCharsets.UTF_8);
        if (responseBody == null || responseBody.isBlank()) {
            return exception.getStatusCode() + " " + exception.getStatusText();
        }
        try {
            return feishuMessage(objectMapper.readTree(responseBody));
        } catch (Exception ignored) {
            return responseBody;
        }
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

    private static String jsonText(JsonNode node, String fieldName) {
        if (node == null) {
            return null;
        }
        return firstText(
                node.path(fieldName).asText(null),
                node.path("data").path(fieldName).asText(null)
        );
    }

    private static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String encodePath(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private record FeishuProfile(
            String openId,
            String unionId,
            String userId,
            String tenantKey,
            String employeeNo,
            String name,
            String enName,
            String avatarUrl,
            String mobile,
            String email,
            String departmentInfo,
            JsonNode rawProfile
    ) {
    }
}
