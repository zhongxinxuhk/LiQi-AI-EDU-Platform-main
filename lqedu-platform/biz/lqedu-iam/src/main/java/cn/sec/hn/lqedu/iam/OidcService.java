package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.AuthRole;
import cn.sec.hn.lqedu.common.error.ApiException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * OIDC 授权码 + PKCE 适配器。
 *
 * <p>授权时生成 state/nonce/code_verifier，并把 state 哈希、nonce、PKCE 校验器
 * 一次性落库；回调时校验 state 一次性、ID Token 签名/issuer/audience/nonce，
 * 再以 code_verifier 换取 token。没有 nonce 或 PKCE 的 OIDC 登录不能进入本适配器。</p>
 */
@Service
public class OidcService implements IdpAuthenticator {

    private static final Logger log = LoggerFactory.getLogger(OidcService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String PROVIDER = "oidc";
    private static final String DEFAULT_SCOPES = "openid profile email";
    private static final String DEFAULT_ROLE_CLAIM = "roles";
    private static final String DEFAULT_TEACHER_ROLES = "teacher,staff,faculty,instructor";
    private static final int AUTH_REQUEST_MINUTES = 10;

    private final OidcAuthRequestStore authRequests;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final Map<String, OidcProvider> providers = new ConcurrentHashMap<>();
    private final Map<String, JsonNode> discoveries = new ConcurrentHashMap<>();

    public OidcService(
            OidcAuthRequestStore authRequests,
            RestClient.Builder restClientBuilder,
            ObjectMapper objectMapper
    ) {
        this.authRequests = authRequests;
        this.restClient = restClientBuilder.build();
        this.objectMapper = objectMapper;
    }

    @Override
    public String type() {
        return "OIDC";
    }

    @Override
    public String authorizationUrl(IdpContext idp, String redirectUri, String state) {
        String stateText = requireText(state, "OIDC state 不能为空。");
        String callback = requireText(redirectUri, "OIDC 登录回调地址未配置。");
        String clientId = requireText(idp.clientId(), "OIDC 身份源未配置 Client ID。");
        OidcProvider provider = provider(idp);

        String nonce = randomToken(32);
        String codeVerifier = randomToken(48);
        String codeChallenge = challenge(codeVerifier);
        authRequests.save(new OidcAuthRequest(
                sha256Hex(stateText),
                idp.organizationId(),
                idp.idpId(),
                callback,
                nonce,
                codeVerifier,
                codeChallenge,
                OffsetDateTime.now().plusMinutes(AUTH_REQUEST_MINUTES)
        ));

        String url = appendQuery(provider.authorizationEndpoint(), "response_type", "code");
        url = appendQuery(url, "client_id", clientId);
        url = appendQuery(url, "redirect_uri", callback);
        url = appendQuery(url, "scope", scopes(idp));
        url = appendQuery(url, "state", stateText);
        url = appendQuery(url, "nonce", nonce);
        url = appendQuery(url, "code_challenge", codeChallenge);
        url = appendQuery(url, "code_challenge_method", "S256");

        String prompt = idp.configText("prompt");
        if (prompt != null) {
            url = appendQuery(url, "prompt", prompt);
        }
        return url;
    }

    @Override
    public AuthenticatedIdentity authenticate(IdpContext idp, String code, String redirectUri) {
        return authenticate(idp, code, redirectUri, null);
    }

    @Override
    public AuthenticatedIdentity authenticate(
            IdpContext idp, String code, String redirectUri, String state) {
        String authorizationCode = requireText(code, "OIDC 授权码不能为空。");
        String stateText = requireText(state, "OIDC state 不能为空。");
        String callback = requireText(redirectUri, "OIDC 登录回调地址未配置。");
        String clientId = requireText(idp.clientId(), "OIDC 身份源未配置 Client ID。");

        OidcAuthRequest request = authRequests.consume(
                        sha256Hex(stateText), idp.organizationId(), idp.idpId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.BAD_REQUEST, "OIDC 登录请求已失效，请重新发起登录。"));
        if (!request.redirectUri().equals(callback)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "OIDC 回调地址与授权请求不一致。");
        }
        if (!request.codeChallenge().equals(challenge(request.codeVerifier()))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "OIDC PKCE 校验器不一致。");
        }

        OidcProvider provider = provider(idp);
        JsonNode token = exchangeToken(provider, idp, authorizationCode, callback, request.codeVerifier());
        String idToken = requireText(text(token, "id_token"), "OIDC 未返回 ID Token。");
        Jwt jwt = validateIdToken(provider, clientId, request.nonce(), idToken);
        String subject = requireText(jwt.getSubject(), "OIDC ID Token 未包含 sub。");

        Map<String, Object> claims = new LinkedHashMap<>(jwt.getClaims());
        JsonNode userInfo = fetchUserInfo(provider, text(token, "access_token"));
        if (userInfo != null) {
            String userInfoSubject = text(userInfo, "sub");
            if (userInfoSubject != null && !subject.equals(userInfoSubject)) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "OIDC 用户信息与 ID Token 的 sub 不一致。");
            }
            userInfo.fields().forEachRemaining(entry -> claims.put(
                    entry.getKey(), objectMapper.convertValue(entry.getValue(), Object.class)));
        }

        String displayName = claimText(claims, "name", "preferred_username", "email");
        String email = claimText(claims, "email");
        String employeeNo = claimText(claims, "employee_number", "employeeNumber", "uid");
        String mobile = claimText(claims, "phone_number", "phone");
        String avatarUrl = claimText(claims, "picture", "avatar");
        String schoolName = claimText(claims, "school", "organization");
        String collegeName = claimText(claims, "department", "college");
        String majorName = claimText(claims, "major");
        String identityNumber = claimText(claims, "identity_number", "identityNumber");
        String departmentInfo = joinNonBlank(" / ", schoolName, collegeName, majorName);

        return new AuthenticatedIdentity(
                PROVIDER,
                subject,
                subject,
                null,
                null,
                idp.organizationCode(),
                employeeNo,
                firstText(employeeNo, claimText(claims, "preferred_username"), subject),
                firstText(displayName, claimText(claims, "preferred_username"), subject),
                null,
                avatarUrl,
                mobile,
                email,
                departmentInfo,
                identityNumber,
                schoolName,
                collegeName,
                majorName,
                role(idp, claims),
                "OIDC",
                claims
        );
    }

    private JsonNode exchangeToken(
            OidcProvider provider,
            IdpContext idp,
            String code,
            String redirectUri,
            String codeVerifier
    ) {
        String clientId = requireText(idp.clientId(), "OIDC 身份源未配置 Client ID。");
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("redirect_uri", redirectUri);
        form.add("client_id", clientId);
        form.add("code_verifier", codeVerifier);
        if (idp.secret() != null && "client_secret_post".equals(provider.tokenAuthMethod())) {
            form.add("client_secret", idp.secret());
        }

        RestClient.RequestBodySpec request = restClient.post()
                .uri(provider.tokenEndpoint())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED);
        if (idp.secret() != null && "client_secret_basic".equals(provider.tokenAuthMethod())) {
            request = request.headers(headers -> headers.setBasicAuth(clientId, idp.secret()));
        }

        try {
            String responseBody = request.body(form).retrieve().body(String.class);
            JsonNode response = parseJson(responseBody, "OIDC token 换取失败：空响应。");
            if (response.hasNonNull("error")) {
                log.info("OIDC token endpoint rejected code, error={}", text(response, "error"));
                throw new ApiException(HttpStatus.UNAUTHORIZED, "OIDC 授权码换取 token 失败。");
            }
            return response;
        } catch (RestClientResponseException exception) {
            log.warn("OIDC token endpoint returned HTTP {}", exception.getStatusCode().value());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "OIDC token 换取失败，请稍后重试。");
        } catch (RestClientException exception) {
            log.warn("OIDC token endpoint unavailable", exception);
            throw new ApiException(HttpStatus.BAD_GATEWAY, "OIDC token 服务连接失败，请稍后重试。");
        }
    }

    private Jwt validateIdToken(OidcProvider provider, String clientId, String nonce, String idToken) {
        NimbusJwtDecoder decoder;
        try {
            decoder = idTokenDecoder(provider.jwksUri());
        } catch (RuntimeException exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "OIDC JWKS 地址不可用。");
        }

        OAuth2TokenValidator<Jwt> validator = new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(provider.issuer()),
                jwt -> {
                    List<String> audience = jwt.getAudience();
                    if (audience == null || !audience.contains(clientId)) {
                        return failure("OIDC ID Token audience 不匹配。");
                    }
                    if (audience.size() > 1 && !clientId.equals(jwt.getClaimAsString("azp"))) {
                        return failure("OIDC ID Token azp 不匹配。");
                    }
                    if (!nonce.equals(jwt.getClaimAsString("nonce"))) {
                        return failure("OIDC ID Token nonce 不匹配。");
                    }
                    return OAuth2TokenValidatorResult.success();
                });
        decoder.setJwtValidator(validator);
        try {
            return decoder.decode(idToken);
        } catch (JwtException exception) {
            log.info("OIDC ID token rejected: {}", exception.getMessage());
            throw new ApiException(HttpStatus.UNAUTHORIZED, "OIDC ID Token 校验失败。");
        }
    }

    /**
     * 生产使用远端 JWKS；契约测试可替换为固定公钥，避免测试依赖外部网络。
     */
    protected NimbusJwtDecoder idTokenDecoder(String jwksUri) {
        return NimbusJwtDecoder.withJwkSetUri(jwksUri).build();
    }

    private JsonNode fetchUserInfo(OidcProvider provider, String accessToken) {
        if (provider.userinfoEndpoint() == null || accessToken == null) {
            return null;
        }
        try {
            String responseBody = restClient.get()
                    .uri(URI.create(provider.userinfoEndpoint()))
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .retrieve()
                    .body(String.class);
            return parseJson(responseBody, "OIDC 用户信息为空。");
        } catch (RestClientException exception) {
            log.warn("OIDC userinfo unavailable, fallback to ID token claims", exception);
            return null;
        }
    }

    private OidcProvider provider(IdpContext idp) {
        String issuer = firstText(idp.configText("issuer"), idp.endpoint());
        if (issuer == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "OIDC 身份源未配置 issuer。");
        }
        String authorizationEndpoint = idp.configText("authorizationUrl");
        String tokenEndpoint = idp.configText("tokenUrl");
        String jwksUri = idp.configText("jwksUrl");
        String userinfoEndpoint = idp.configText("userinfoUrl");

        JsonNode discovery = null;
        if (authorizationEndpoint == null || tokenEndpoint == null || jwksUri == null) {
            discovery = discovery(issuer);
            if (authorizationEndpoint == null) {
                authorizationEndpoint = text(discovery, "authorization_endpoint");
            }
            if (tokenEndpoint == null) {
                tokenEndpoint = text(discovery, "token_endpoint");
            }
            if (jwksUri == null) {
                jwksUri = text(discovery, "jwks_uri");
            }
            if (userinfoEndpoint == null) {
                userinfoEndpoint = text(discovery, "userinfo_endpoint");
            }
        }
        if (authorizationEndpoint == null || tokenEndpoint == null || jwksUri == null) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "OIDC 提供方缺少必要端点。");
        }

        String tokenAuthMethod = firstText(
                idp.configText("tokenAuthMethod"),
                tokenAuthMethod(discovery),
                "client_secret_basic");
        String cacheKey = String.join("|",
                issuer, authorizationEndpoint, tokenEndpoint, jwksUri,
                nullToEmpty(userinfoEndpoint), tokenAuthMethod);
        String finalAuthorizationEndpoint = authorizationEndpoint;
        String finalTokenEndpoint = tokenEndpoint;
        String finalJwksUri = jwksUri;
        String finalUserinfoEndpoint = userinfoEndpoint;
        String finalTokenAuthMethod = tokenAuthMethod;
        return providers.computeIfAbsent(cacheKey, ignored -> new OidcProvider(
                stripTrailingSlash(issuer),
                finalAuthorizationEndpoint,
                finalTokenEndpoint,
                finalJwksUri,
                finalUserinfoEndpoint,
                finalTokenAuthMethod
        ));
    }

    private JsonNode discovery(String issuer) {
        String url = stripTrailingSlash(issuer) + "/.well-known/openid-configuration";
        JsonNode cached = discoveries.get(url);
        if (cached != null) {
            return cached;
        }
        try {
            String responseBody = restClient.get()
                    .uri(URI.create(url))
                    .retrieve()
                    .body(String.class);
            JsonNode document = parseJson(responseBody, "OIDC 发现文档为空。");
            String discoveredIssuer = text(document, "issuer");
            if (discoveredIssuer != null
                    && !stripTrailingSlash(issuer).equals(stripTrailingSlash(discoveredIssuer))) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "OIDC 发现文档 issuer 不匹配。");
            }
            discoveries.put(url, document);
            return document;
        } catch (RestClientResponseException exception) {
            log.warn("OIDC discovery returned HTTP {}", exception.getStatusCode().value());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "OIDC 发现文档获取失败。");
        } catch (RestClientException exception) {
            log.warn("OIDC discovery unavailable", exception);
            throw new ApiException(HttpStatus.BAD_GATEWAY, "OIDC 提供方连接失败，请稍后重试。");
        }
    }

    private AuthRole role(IdpContext idp, Map<String, Object> claims) {
        String roleClaim = firstText(idp.configText("roleClaim"), DEFAULT_ROLE_CLAIM);
        List<String> values = claimValues(claims, roleClaim, "roles", "role");
        if (values.stream().anyMatch(value -> matches(value, idp.configText("adminRoleValues")))) {
            return AuthRole.admin;
        }
        if (values.stream().anyMatch(value -> matches(
                value, firstText(idp.configText("teacherRoleValues"), DEFAULT_TEACHER_ROLES)))) {
            return AuthRole.teacher;
        }
        return AuthRole.student;
    }

    private boolean matches(String value, String configured) {
        if (value == null || configured == null) {
            return false;
        }
        String normalized = value.toLowerCase(Locale.ROOT);
        for (String candidate : configured.split(",")) {
            String token = candidate.trim().toLowerCase(Locale.ROOT);
            if (!token.isEmpty() && normalized.contains(token)) {
                return true;
            }
        }
        return false;
    }

    private String scopes(IdpContext idp) {
        String configured = firstText(idp.configText("scopes"), DEFAULT_SCOPES);
        return configured.matches("(?s).*(^|\\s)openid(\\s|$).*")
                ? configured
                : "openid " + configured;
    }

    private String tokenAuthMethod(JsonNode discovery) {
        if (discovery == null) {
            return null;
        }
        JsonNode methods = discovery.path("token_endpoint_auth_methods_supported");
        if (methods.isArray()) {
            for (JsonNode method : methods) {
                String value = clean(method.asText(null));
                if ("client_secret_basic".equals(value) || "client_secret_post".equals(value)) {
                    return value;
                }
            }
        }
        return null;
    }

    private String claimText(Map<String, Object> claims, String... names) {
        List<String> values = claimValues(claims, names);
        return values.isEmpty() ? null : values.get(0);
    }

    private List<String> claimValues(Map<String, Object> claims, String... names) {
        List<String> values = new java.util.ArrayList<>();
        for (String name : names) {
            Object value = claims.get(name);
            if (value == null) {
                continue;
            }
            if (value instanceof Collection<?> collection) {
                for (Object item : collection) {
                    String text = clean(String.valueOf(item));
                    if (text != null) {
                        values.add(text);
                    }
                }
            } else if (value.getClass().isArray()) {
                int length = java.lang.reflect.Array.getLength(value);
                for (int i = 0; i < length; i++) {
                    String text = clean(String.valueOf(java.lang.reflect.Array.get(value, i)));
                    if (text != null) {
                        values.add(text);
                    }
                }
            } else {
                String text = clean(String.valueOf(value));
                if (text != null) {
                    values.add(text);
                }
            }
        }
        return values;
    }

    private String appendQuery(String base, String name, String value) {
        return base + (base.contains("?") ? "&" : "?")
                + name + "=" + URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private JsonNode parseJson(String body, String emptyMessage) {
        if (body == null || body.isBlank()) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, emptyMessage);
        }
        try {
            return objectMapper.readTree(body);
        } catch (Exception exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "OIDC 返回了无法解析的响应。");
        }
    }

    private String randomToken(int bytes) {
        byte[] random = new byte[bytes];
        RANDOM.nextBytes(random);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }

    private String challenge(String verifier) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(
                sha256(verifier.getBytes(StandardCharsets.UTF_8)));
    }

    private String sha256Hex(String value) {
        byte[] digest = sha256(value.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            hex.append(String.format("%02x", b));
        }
        return hex.toString();
    }

    private byte[] sha256(byte[] value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value);
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 不可用", exception);
        }
    }

    private String stripTrailingSlash(String value) {
        String result = value;
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private String text(JsonNode node, String field) {
        if (node == null) {
            return null;
        }
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : clean(value.asText());
    }

    private String joinNonBlank(String separator, String... values) {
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

    private static OAuth2TokenValidatorResult failure(String description) {
        return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", description, null));
    }

    private static String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
        return value.strip();
    }

    private static String firstText(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.strip();
            }
        }
        return null;
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String text = value.strip();
        return text.isEmpty() ? null : text;
    }

    private record OidcProvider(
            String issuer,
            String authorizationEndpoint,
            String tokenEndpoint,
            String jwksUri,
            String userinfoEndpoint,
            String tokenAuthMethod
    ) {
    }
}