package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.AuthRole;

import cn.sec.hn.lqedu.common.dto.IdentityResponse;

import cn.sec.hn.lqedu.common.error.ApiException;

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
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class FeishuService {
    private static final Logger log = LoggerFactory.getLogger(FeishuService.class);
    private static final String AUTHORIZE_URL = "https://accounts.feishu.cn/open-apis/authen/v1/authorize";
    private static final String TOKEN_URL = "https://accounts.feishu.cn/oauth/v3/token";
    private static final String TENANT_TOKEN_URL = "https://open.feishu.cn/open-apis/auth/v3/tenant_access_token/internal";
    private static final String USER_INFO_URL = "https://open.feishu.cn/open-apis/authen/v1/user_info";
    private static final String CONTACT_USER_URL = "https://open.feishu.cn/open-apis/contact/v3/users/";
    private static final String CONTACT_DEPARTMENT_URL = "https://open.feishu.cn/open-apis/contact/v3/departments/";
    private static final String TENANT_INFO_URL = "https://open.feishu.cn/open-apis/tenant/v2/tenant/query";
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

    public List<FeishuAppOption> listApps() {
        return configuredApps().stream()
                .filter(app -> app.enabled() && app.appId() != null && app.appSecret() != null)
                .map(app -> new FeishuAppOption(app.appId(), app.organization()))
                .toList();
    }

    public List<FeishuAppResponse> listAppsForAdmin() {
        return configuredApps().stream().map(this::toAppResponse).toList();
    }

    @Transactional
    public List<FeishuAppResponse> replaceApps(List<FeishuAppSyncItem> items) {
        List<FeishuAppRecord> records = new ArrayList<>();
        Set<String> appIds = new HashSet<>();
        if (items != null) {
            for (FeishuAppSyncItem item : items) {
                String organization = requireText(item.organization(), "飞书应用所属组织不能为空。");
                String appId = requireText(item.appId(), "飞书 App ID 不能为空。");
                String appSecret = requireText(item.appSecret(), "飞书 App Secret 不能为空。");
                if (!appIds.add(appId)) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "飞书 App ID 重复：" + appId);
                }
                records.add(new FeishuAppRecord(
                        clean(item.channelId()),
                        organization,
                        appId,
                        appSecret,
                        clean(item.scopes()),
                        clean(item.redirectUri()),
                        item.enabled() == null || item.enabled()
                ));
            }
        }
        repository.replaceFeishuApps(records);
        return listAppsForAdmin();
    }

    public FeishuAuthorizationResponse buildAuthorizationUrl(FeishuAuthorizationRequest request) {
        FeishuAppRecord config = requireApp(request.appId());
        String redirectUri = firstText(request.redirectUri(), config.redirectUri());

        if (redirectUri == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "飞书登录回调地址未配置。");
        }

        StringBuilder url = new StringBuilder(AUTHORIZE_URL)
                .append("?client_id=").append(encode(config.appId()))
                .append("&response_type=code")
                .append("&redirect_uri=").append(encode(redirectUri))
                .append("&scope=").append(encode(firstText(config.scopes(), DEFAULT_SCOPES)));

        String state = clean(request.state());
        if (state != null) {
            url.append("&state=").append(encode(state));
        }

        return new FeishuAuthorizationResponse(url.toString());
    }

    @Transactional
    public IdentityResponse loginWithCode(FeishuCallbackRequest request) {
        String code = requireText(request.code(), "飞书授权码不能为空。");
        FeishuAppRecord config = requireApp(request.appId());
        String redirectUri = firstText(request.redirectUri(), config.redirectUri());

        JsonNode token = exchangeToken(config, code, redirectUri);
        String accessToken = requireText(
                firstText(jsonText(token, "access_token"), jsonText(token, "user_access_token")),
                "飞书未返回 user_access_token。"
        );
        JsonNode userInfo = fetchUserInfo(accessToken);
        String tenantAccessToken = fetchTenantAccessToken(config);
        JsonNode contactUser = fetchContactUser(tenantAccessToken, userInfo.path("open_id").asText(null));
        JsonNode tenantInfo = fetchTenantInfo(tenantAccessToken);

        try {
            FeishuProfile profile = mergeProfile(tenantAccessToken, userInfo, contactUser, tenantInfo);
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
            UUID externalIdentityId = repository.upsertExternalIdentity(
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
            repository.upsertExternalIdentityProfile(
                    user.id(),
                    externalIdentityId,
                    profile.userId(),
                    profile.organizationInfo(),
                    profile.departmentInfo(),
                    profile.jobTitle()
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

    private JsonNode exchangeToken(FeishuAppRecord config, String code, String redirectUri) {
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

    private String fetchTenantAccessToken(FeishuAppRecord config) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("app_id", config.appId());
        body.put("app_secret", config.appSecret());

        try {
            String responseBody = restClient.post()
                    .uri(TENANT_TOKEN_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            JsonNode response = parseFeishuJson(responseBody, "飞书 tenant_access_token 获取失败：空响应");
            if (response != null && response.path("code").asInt(-1) == 0) {
                return requireText(response.path("tenant_access_token").asText(null), "飞书未返回 tenant_access_token。");
            }
            log.warn("Feishu tenant_access_token request failed: {}", feishuMessage(response));
        } catch (RestClientResponseException exception) {
            log.warn("Feishu tenant_access_token request failed: {}", feishuMessage(exception));
        } catch (RestClientException exception) {
            log.warn("Feishu tenant_access_token service unavailable", exception);
        }
        return null;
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
        if (accessToken == null || openId == null || openId.isBlank()) {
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
            log.warn("Feishu contact user request failed: {}", feishuMessage(response));
        } catch (RestClientResponseException exception) {
            log.warn("Feishu contact user request failed: {}", feishuMessage(exception));
        } catch (RuntimeException exception) {
            log.warn("Feishu contact user service unavailable", exception);
            return objectMapper.createObjectNode();
        }
        return objectMapper.createObjectNode();
    }

    private JsonNode fetchTenantInfo(String accessToken) {
        if (accessToken == null) {
            return objectMapper.createObjectNode();
        }
        try {
            String responseBody = restClient.get()
                    .uri(TENANT_INFO_URL)
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .retrieve()
                    .body(String.class);
            JsonNode response = parseFeishuJson(responseBody, "飞书组织信息获取失败：空响应");

            if (response != null && response.path("code").asInt(-1) == 0) {
                JsonNode data = response.path("data");
                JsonNode tenant = data.path("tenant");
                return tenant.isMissingNode() || tenant.isEmpty() ? data : tenant;
            }
            log.warn("Feishu tenant info request failed: {}", feishuMessage(response));
        } catch (RestClientResponseException exception) {
            log.warn("Feishu tenant info request failed: {}", feishuMessage(exception));
        } catch (RuntimeException exception) {
            log.warn("Feishu tenant info service unavailable", exception);
            return objectMapper.createObjectNode();
        }
        return objectMapper.createObjectNode();
    }

    private FeishuProfile mergeProfile(String accessToken, JsonNode userInfo, JsonNode contactUser, JsonNode tenantInfo) {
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
        String organizationInfo = organizationInfo(contactUser, userInfo, tenantInfo);
        String departmentInfo = departmentInfo(accessToken, contactUser);
        String jobTitle = firstText(
                contactUser.path("job_title").asText(null),
                contactUser.path("work_info").path("job_title").asText(null),
                contactUser.path("employee_info").path("job_title").asText(null),
                contactUser.path("position").asText(null),
                contactUser.path("work_info").path("position").asText(null),
                userInfo.path("job_title").asText(null)
        );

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
                organizationInfo,
                departmentInfo,
                jobTitle != null ? jobTitle : "无职务",
                contactUser.isMissingNode() || contactUser.isEmpty() ? userInfo : contactUser
        );
    }

    private String organizationInfo(JsonNode contactUser, JsonNode userInfo, JsonNode tenantInfo) {
        String tenantName = firstText(
                tenantDisplayName(tenantInfo),
                tenantDisplayName(contactUser.path("tenant")),
                tenantDisplayName(userInfo.path("tenant")),
                userInfo.path("tenant_name").asText(null),
                userInfo.path("tenant_display_name").asText(null),
                userInfo.path("enterprise_name").asText(null),
                userInfo.path("company_name").asText(null)
        );
        if (tenantName != null) {
            return tenantName;
        }
        JsonNode path = contactUser.path("department_path");
        if (path.isArray() && !path.isEmpty()) {
            String name = departmentName(path.get(0));
            if (name != null) {
                return name;
            }
        }
        return null;
    }

    private String departmentInfo(String accessToken, JsonNode contactUser) {
        List<String> paths = new ArrayList<>();
        JsonNode path = contactUser.path("department_path");
        if (path.isArray() && !path.isEmpty()) {
            StringBuilder builder = new StringBuilder();
            for (JsonNode department : path) {
                String name = departmentName(department);
                if (name != null) {
                    if (!builder.isEmpty()) {
                        builder.append(" / ");
                    }
                    builder.append(name);
                }
            }
            if (!builder.isEmpty()) {
                paths.add(builder.toString());
            }
        }
        JsonNode ids = contactUser.path("department_ids");
        if (ids.isArray() && !ids.isEmpty()) {
            for (JsonNode idNode : ids) {
                String departmentId = clean(idNode.asText(null));
                String departmentPath = departmentPath(accessToken, departmentId);
                if (departmentPath != null && !paths.contains(departmentPath)) {
                    paths.add(departmentPath);
                }
            }
        }
        return paths.isEmpty() ? null : String.join("；", paths);
    }

    private String departmentPath(String accessToken, String departmentId) {
        if (departmentId == null) {
            return null;
        }

        List<String> names = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        String currentId = departmentId;
        for (int depth = 0; currentId != null && depth < 20 && visited.add(currentId); depth++) {
            JsonNode department = fetchDepartment(accessToken, currentId);
            String name = departmentName(department);
            if (name != null) {
                names.add(name);
            } else if (!department.isMissingNode() && !department.isEmpty()) {
                log.warn("Feishu department {} returned without readable name fields: {}", currentId, department);
            }
            currentId = firstText(
                    department.path("parent_department_id").asText(null),
                    department.path("parent_id").asText(null)
            );
            if ("0".equals(currentId) || "root".equalsIgnoreCase(currentId)) {
                currentId = null;
            }
        }

        if (names.isEmpty()) {
            return null;
        }
        Collections.reverse(names);
        return String.join(" / ", names);
    }

    private JsonNode fetchDepartment(String accessToken, String departmentId) {
        if (accessToken == null) {
            return objectMapper.createObjectNode();
        }
        try {
            String responseBody = restClient.get()
                    .uri(CONTACT_DEPARTMENT_URL + encodePath(departmentId) + "?department_id_type=open_department_id")
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .retrieve()
                    .body(String.class);
            JsonNode response = parseFeishuJson(responseBody, "飞书部门信息获取失败：空响应");

            if (response != null && response.path("code").asInt(-1) == 0) {
                return response.path("data").path("department");
            }
            log.warn("Feishu department request failed: {}", feishuMessage(response));
        } catch (RestClientResponseException exception) {
            log.warn("Feishu department request failed: {}", feishuMessage(exception));
        } catch (RuntimeException exception) {
            log.warn("Feishu department service unavailable", exception);
            return objectMapper.createObjectNode();
        }
        return objectMapper.createObjectNode();
    }

    private String departmentName(JsonNode department) {
        if (department == null || department.isMissingNode()) {
            return null;
        }
        return firstText(
                department.path("department_name").path("i18n_name").path("zh_cn").asText(null),
                department.path("department_name").path("name").asText(null),
                department.path("i18n_name").path("zh_cn").asText(null),
                department.path("i18n_name").path("zh_cn").path("name").asText(null),
                department.path("name").asText(null)
        );
    }

    private String tenantDisplayName(JsonNode tenant) {
        if (tenant == null || tenant.isMissingNode()) {
            return null;
        }
        return firstText(
                tenant.path("tenant").path("display_name").asText(null),
                tenant.path("tenant").path("name").asText(null),
                tenant.path("tenant").path("tenant_name").asText(null),
                tenant.path("display_name").asText(null),
                tenant.path("name").asText(null),
                tenant.path("tenant_name").asText(null),
                tenant.path("full_domain").asText(null),
                tenant.path("domain").asText(null),
                tenant.path("enterprise_name").asText(null),
                tenant.path("company_name").asText(null)
        );
    }

    private String buildFeishuUsername(FeishuProfile profile) {
        String suffix = firstText(profile.employeeNo(), profile.userId(), profile.openId());
        return "feishu_" + suffix;
    }

    private FeishuAppRecord requireApp(String requestedAppId) {
        List<FeishuAppRecord> apps = configuredApps().stream()
                .filter(app -> app.enabled() && app.appId() != null && app.appSecret() != null)
                .toList();
        if (apps.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "飞书登录尚未配置或未启用。");
        }
        String appId = clean(requestedAppId);
        if (appId == null) {
            if (apps.size() == 1) {
                return apps.get(0);
            }
            throw new ApiException(HttpStatus.BAD_REQUEST, "存在多个飞书组织应用，请先选择所属组织。");
        }
        return apps.stream()
                .filter(app -> appId.equals(app.appId()))
                .findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "飞书应用不存在或已停用。"));
    }

    private List<FeishuAppRecord> configuredApps() {
        List<FeishuAppRecord> apps = repository.listFeishuApps();
        if (!apps.isEmpty()) {
            return apps;
        }
        if (repository.hasFeishuAppSync()) {
            return List.of();
        }
        return repository.findFeishuConfig()
                .filter(config -> config.appId() != null && config.appSecret() != null)
                .map(config -> List.of(new FeishuAppRecord(
                        "legacy",
                        "默认组织",
                        config.appId(),
                        config.appSecret(),
                        config.scopes(),
                        config.redirectUri(),
                        config.enabled()
                )))
                .orElse(List.of());
    }

    private FeishuAppResponse toAppResponse(FeishuAppRecord app) {
        return new FeishuAppResponse(
                app.channelId(),
                app.organization(),
                app.appId(),
                maskSecret(app.appSecret()),
                app.enabled()
        );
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
            String organizationInfo,
            String departmentInfo,
            String jobTitle,
            JsonNode rawProfile
    ) {
    }
}
