package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.AuthRole;
import cn.sec.hn.lqedu.common.error.ApiException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 通用 OAuth2 授权码适配器基类。
 *
 * <p>五个内置渠道只在“授权 URL 参数、token 请求格式、用户信息读取”上不同，
 * 其余回调地址、错误处理、身份字段规范化与角色映射在这里统一完成。</p>
 */
public abstract class AbstractOAuth2IdpService implements IdpAuthenticator {

    protected record OAuth2Provider(
            String type,
            String provider,
            String label,
            String authorizationUrl,
            String tokenUrl,
            String userinfoUrl,
            String defaultScopes,
            String clientIdParameter,
            boolean includeResponseType
    ) {
    }

    /**
     * token 响应已统一为 access_token + open_id；response 保留原始响应供渠道读取额外字段。
     */
    protected record Token(String accessToken, String openId, JsonNode response) {
    }

    protected record OAuth2User(
            String subject,
            String providerUserId,
            String openId,
            String unionId,
            String username,
            String displayName,
            String avatarUrl,
            String email,
            String mobile,
            String departmentInfo,
            Map<String, Object> raw
    ) {
    }

    protected final RestClient restClient;
    protected final ObjectMapper objectMapper;

    protected AbstractOAuth2IdpService(RestClient.Builder restClientBuilder, ObjectMapper objectMapper) {
        this.restClient = restClientBuilder.build();
        this.objectMapper = objectMapper;
    }

    protected abstract OAuth2Provider provider();

    protected abstract Token exchangeToken(IdpContext idp, String code, String redirectUri);

    protected abstract OAuth2User fetchUser(IdpContext idp, Token token);

    @Override
    public String type() {
        return provider().type();
    }

    @Override
    public String authorizationUrl(IdpContext idp, String redirectUri, String state) {
        OAuth2Provider provider = provider();
        String clientId = requireText(
                idp.clientId(), provider.label() + "身份源未配置应用 ID。");
        String callback = callbackUrl(idp, redirectUri);
        StringBuilder url = new StringBuilder(firstText(
                idp.configText("authorizationUrl"),
                idp.endpoint(),
                provider.authorizationUrl()));

        if (provider.includeResponseType()) {
            appendQuery(url, "response_type", "code");
        }
        appendQuery(url, provider.clientIdParameter(), clientId);
        appendQuery(url, "redirect_uri", callback);
        appendQuery(url, "scope", scopes(idp));
        if (clean(state) != null) {
            appendQuery(url, "state", clean(state));
        }
        return url.toString();
    }

    @Override
    public AuthenticatedIdentity authenticate(IdpContext idp, String code, String redirectUri) {
        OAuth2Provider provider = provider();
        String authorizationCode = requireText(code, provider.label() + "授权码不能为空。");
        String callback = callbackUrl(idp, redirectUri);
        Token token = exchangeToken(idp, authorizationCode, callback);
        OAuth2User user = fetchUser(idp, token);
        String subject = requireText(
                user.subject(), provider.label() + "未返回用户唯一标识。");
        String username = firstText(user.username(), user.providerUserId(), subject);
        String displayName = firstText(user.displayName(), username, subject);

        return new AuthenticatedIdentity(
                provider.provider(),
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
                role(idp),
                provider.label(),
                user.raw() == null ? Map.of() : user.raw()
        );
    }

    protected String tokenUrl(IdpContext idp) {
        return firstText(idp.configText("tokenUrl"), provider().tokenUrl());
    }

    protected String userinfoUrl(IdpContext idp) {
        return firstText(idp.configText("userinfoUrl"), provider().userinfoUrl());
    }

    protected String callbackUrl(IdpContext idp, String redirectUri) {
        String callback = firstText(
                redirectUri,
                idp.configText("redirectUri"),
                idp.configText("redirect_uri"));
        if (callback == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, provider().label() + "登录回调地址未配置。");
        }
        return callback;
    }

    protected String scopes(IdpContext idp) {
        return firstText(idp.configText("scopes"), provider().defaultScopes());
    }

    protected JsonNode postForm(
            String url,
            MultiValueMap<String, String> form,
            Consumer<HttpHeaders> headers,
            String action
    ) {
        RestClient.RequestBodySpec request = restClient.post()
                .uri(URI.create(url))
                .contentType(MediaType.APPLICATION_FORM_URLENCODED);
        if (headers != null) {
            request = request.headers(headers);
        }
        try {
            String body = request.body(form).retrieve().body(String.class);
            return parseJson(body, action);
        } catch (RestClientResponseException exception) {
            throw gateway(action, exception);
        } catch (RestClientException exception) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY, action + "：服务连接失败，请稍后重试。");
        }
    }

    protected JsonNode postJson(
            String url,
            Object body,
            Consumer<HttpHeaders> headers,
            String action
    ) {
        RestClient.RequestBodySpec request = restClient.post()
                .uri(URI.create(url))
                .contentType(MediaType.APPLICATION_JSON);
        if (headers != null) {
            request = request.headers(headers);
        }
        try {
            String response = request.body(body).retrieve().body(String.class);
            return parseJson(response, action);
        } catch (RestClientResponseException exception) {
            throw gateway(action, exception);
        } catch (RestClientException exception) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY, action + "：服务连接失败，请稍后重试。");
        }
    }

    protected JsonNode getJson(String url, Consumer<HttpHeaders> headers, String action) {
        RestClient.RequestHeadersSpec<?> request = restClient.get().uri(URI.create(url));
        if (headers != null) {
            request = request.headers(headers);
        }
        try {
            String body = request.retrieve().body(String.class);
            return parseJson(body, action);
        } catch (RestClientResponseException exception) {
            throw gateway(action, exception);
        } catch (RestClientException exception) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY, action + "：服务连接失败，请稍后重试。");
        }
    }

    protected JsonNode parseJson(String body, String action) {
        if (body == null || body.isBlank()) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, action + "：空响应。");
        }
        try {
            return objectMapper.readTree(body);
        } catch (Exception exception) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY, action + "：返回了无法解析的响应。");
        }
    }

    protected String text(JsonNode node, String... paths) {
        for (String path : paths) {
            JsonNode current = node;
            for (String part : path.split("\\.")) {
                if (current == null || current.isNull()) {
                    break;
                }
                current = current.get(part);
            }
            if (current != null && !current.isNull()) {
                String value = clean(current.asText(null));
                if (value != null) {
                    return value;
                }
            }
        }
        return null;
    }

    protected Map<String, Object> raw(JsonNode node) {
        if (node == null || node.isNull()) {
            return Map.of();
        }
        return objectMapper.convertValue(node, new TypeReference<>() {
        });
    }

    protected MultiValueMap<String, String> form() {
        return new org.springframework.util.LinkedMultiValueMap<>();
    }

    protected String appendQuery(String base, String name, String value) {
        if (value == null || value.isBlank()) {
            return base;
        }
        return base + (base.contains("?") ? "&" : "?")
                + encode(name) + "=" + encode(value);
    }

    protected String appendQuery(StringBuilder base, String name, String value) {
        if (value == null || value.isBlank()) {
            return base.toString();
        }
        base.append(base.indexOf("?") >= 0 ? "&" : "?")
                .append(encode(name)).append("=").append(encode(value));
        return base.toString();
    }

    protected String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    protected AuthRole role(IdpContext idp) {
        String configured = firstText(idp.configText("role"), idp.configText("defaultRole"));
        if (configured == null) {
            return AuthRole.student;
        }
        try {
            return AuthRole.valueOf(configured.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "身份源角色配置不合法：" + configured);
        }
    }

    protected String joinNonBlank(String separator, String... values) {
        StringBuilder result = new StringBuilder();
        for (String value : values) {
            if (value == null || value.isBlank()) {
                continue;
            }
            if (!result.isEmpty()) {
                result.append(separator);
            }
            result.append(value.strip());
        }
        return result.isEmpty() ? null : result.toString();
    }

    protected static String firstText(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.strip();
            }
        }
        return null;
    }

    protected static String requireText(String value, String message) {
        String text = clean(value);
        if (text == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
        return text;
    }

    protected static String clean(String value) {
        if (value == null) {
            return null;
        }
        String text = value.strip();
        return text.isEmpty() ? null : text;
    }

    private ApiException gateway(String action, RestClientResponseException exception) {
        return new ApiException(
                HttpStatus.BAD_GATEWAY,
                action + "：HTTP " + exception.getStatusCode().value());
    }
}
