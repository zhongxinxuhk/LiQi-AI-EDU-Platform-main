package cn.sec.hn.lqedu.contract;

import cn.sec.hn.lqedu.audit.AuditLogService;
import cn.sec.hn.lqedu.common.dto.IdentityResponse;
import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.iam.AuthenticatedIdentity;
import cn.sec.hn.lqedu.iam.ExternalIdentityLoginService;
import cn.sec.hn.lqedu.iam.IdpContext;
import cn.sec.hn.lqedu.iam.IdpResolver;
import cn.sec.hn.lqedu.iam.OidcAuthRequest;
import cn.sec.hn.lqedu.iam.OidcAuthRequestStore;
import cn.sec.hn.lqedu.iam.OidcService;
import cn.sec.hn.lqedu.iam.OrganizationAuthController;
import cn.sec.hn.lqedu.iam.OrganizationAuthService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * OIDC 授权码 + PKCE 契约：授权地址必须带 state/nonce/PKCE，
 * 回调必须消费 state 并校验 ID Token 的签名、issuer、audience、nonce。
 */
class OidcAuthControllerContractTest {

    private final UUID organizationId = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private final UUID idpId = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private final String redirectUri = "https://edu.example/oidc/callback";
    private final String redirectUriJson = "https://edu.example/oidc/callback";
    private final ObjectMapper objectMapper = new ObjectMapper();

    private MockRestServiceServer server;
    private ExternalIdentityLoginService loginService;
    private AuditLogService auditLogService;
    private OidcAuthRequestStore authRequests;
    private MockMvc mockMvc;
    private IdpContext idp;
    private OidcService oidcService;
    private RSAKey rsaKey;
    private AtomicReference<OidcAuthRequest> savedRequest;
    private Map<String, String> authorizationQuery;

    @BeforeEach
    void setUp() throws Exception {
        IdpResolver idpResolver = mock(IdpResolver.class);
        loginService = mock(ExternalIdentityLoginService.class);
        auditLogService = mock(AuditLogService.class);
        authRequests = mock(OidcAuthRequestStore.class);
        savedRequest = new AtomicReference<>();
        rsaKey = new RSAKeyGenerator(2048).keyID("test-key").generate();

        idp = new IdpContext(
                organizationId, "hnu", "湖南大学", idpId, "console-idp",
                "校园 OIDC", "OIDC", "REDIRECT",
                "https://idp.example", "client-1", "client-secret",
                Map.of(
                        "issuer", "https://idp.example",
                        "authorizationUrl", "https://idp.example/authorize",
                        "tokenUrl", "https://idp.example/token",
                        "jwksUrl", "https://idp.example/jwks",
                        "userinfoUrl", "https://idp.example/userinfo",
                        "roleClaim", "roles",
                        "teacherRoleValues", "teacher,staff",
                        "adminRoleValues", "admin"));
        when(idpResolver.requireActive("hnu", idpId.toString())).thenReturn(idp);

        doAnswer(invocation -> {
            savedRequest.set(invocation.getArgument(0));
            return null;
        }).when(authRequests).save(any(OidcAuthRequest.class));
        when(authRequests.consume(anyString(), eq(organizationId), eq(idpId)))
                .thenAnswer(invocation -> {
                    OidcAuthRequest current = savedRequest.get();
                    return current != null && current.stateHash().equals(invocation.getArgument(0))
                            ? Optional.of(current) : Optional.empty();
                });

        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        oidcService = new TestOidcService(authRequests, builder, objectMapper, rsaKey);
        OrganizationAuthService authService = new OrganizationAuthService(
                mock(JdbcTemplate.class), idpResolver, loginService, List.of(oidcService));
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new OrganizationAuthController(authService, auditLogService))
                .build();
    }

    @Test
    void authorizeBuildsOidcUrlWithStateNonceAndPkce() throws Exception {
        String state = authorize();

        assertThat(state).isEqualTo("state-1");
        assertThat(authorizationQuery.get("response_type")).isEqualTo("code");
        assertThat(authorizationQuery.get("client_id")).isEqualTo("client-1");
        assertThat(authorizationQuery.get("redirect_uri")).isEqualTo(redirectUriJson);
        assertThat(authorizationQuery.get("scope")).contains("openid");
        assertThat(authorizationQuery.get("state")).isEqualTo("state-1");
        assertThat(authorizationQuery.get("nonce")).isNotBlank().isEqualTo(savedRequest.get().nonce());
        assertThat(authorizationQuery.get("code_challenge_method")).isEqualTo("S256");
        assertThat(authorizationQuery.get("code_challenge"))
                .isEqualTo(pkceChallenge(savedRequest.get().codeVerifier()));
    }

    @Test
    void callbackValidatesIdTokenAndDelegatesPersistence() throws Exception {
        String state = authorize();
        String idToken = idToken(savedRequest.get().nonce());

        server.expect(requestTo("https://idp.example/token"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(header("Authorization", org.hamcrest.Matchers.startsWith("Basic ")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("grant_type=authorization_code")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("code=code-1")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "code_verifier=" + savedRequest.get().codeVerifier())))
                .andRespond(withSuccess(objectMapper.writeValueAsString(Map.of(
                        "access_token", "access-1",
                        "token_type", "Bearer",
                        "id_token", idToken
                )), MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://idp.example/userinfo"))
                .andExpect(header("Authorization", "Bearer access-1"))
                .andRespond(withSuccess("""
                        {"sub":"alice","email":"alice@hnu.edu.cn"}
                        """, MediaType.APPLICATION_JSON));

        UUID userId = UUID.randomUUID();
        when(loginService.login(eq(idp), any())).thenReturn(new IdentityResponse(
                userId, "hnu_T001", List.of(), List.of(), null, "ACTIVE", false, false));

        mockMvc.perform(post("/api/auth/callback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orgCode\":\"hnu\",\"idpId\":\"" + idpId
                                + "\",\"code\":\"code-1\",\"state\":\"" + state
                                + "\",\"redirectUri\":\"" + redirectUriJson + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("hnu_T001"));

        ArgumentCaptor<AuthenticatedIdentity> identity = ArgumentCaptor.forClass(AuthenticatedIdentity.class);
        verify(loginService).login(eq(idp), identity.capture());
        assertThat(identity.getValue().provider()).isEqualTo("oidc");
        assertThat(identity.getValue().externalSubjectId()).isEqualTo("alice");
        assertThat(identity.getValue().employeeNo()).isEqualTo("T001");
        assertThat(identity.getValue().displayName()).isEqualTo("Alice Zhang");
        assertThat(identity.getValue().email()).isEqualTo("alice@hnu.edu.cn");
        assertThat(identity.getValue().departmentInfo()).isEqualTo("信息学院");
        assertThat(identity.getValue().role().name()).isEqualTo("teacher");
        assertThat(identity.getValue().displayLabel()).isEqualTo("OIDC");
        verify(authRequests).consume(eq(sha256Hex(state)), eq(organizationId), eq(idpId));
        verify(auditLogService).recordLogin(any(IdentityResponse.class), eq("身份源登录"),
                eq(true), eq(null), eq("hnu/" + idpId), any());
        server.verify();
    }

    @Test
    void callbackRejectsUnknownStateBeforeContactingProvider() {
        assertThatThrownBy(() -> oidcService.authenticate(idp, "code-1", redirectUri, "unknown-state"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("已失效");
        verifyNoInteractions(loginService);
    }

    @Test
    void callbackRejectsNonceMismatch() throws Exception {
        String state = authorize();
        String idToken = idToken("wrong-nonce");

        server.expect(requestTo("https://idp.example/token"))
                .andRespond(withSuccess(objectMapper.writeValueAsString(Map.of(
                        "access_token", "access-1",
                        "token_type", "Bearer",
                        "id_token", idToken
                )), MediaType.APPLICATION_JSON));

        Throwable thrown = catchThrowable(
                () -> oidcService.authenticate(idp, "code-1", redirectUri, state));
        assertThat(thrown).isInstanceOf(ApiException.class);
        assertThat(((ApiException) thrown).status()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(thrown).hasMessageContaining("ID Token");
        verifyNoInteractions(loginService);
        server.verify();
    }

    private String authorize() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/authorize")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orgCode\":\"hnu\",\"idpId\":\"" + idpId
                                + "\",\"redirectUri\":\"" + redirectUriJson
                                + "\",\"state\":\"state-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("REDIRECT"))
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        authorizationQuery = query(URI.create(body.path("authorizationUrl").asText()));
        return authorizationQuery.get("state");
    }

    private Map<String, String> query(URI uri) {
        Map<String, String> values = new LinkedHashMap<>();
        String query = uri.getRawQuery();
        if (query == null) {
            return values;
        }
        for (String pair : query.split("&")) {
            String[] parts = pair.split("=", 2);
            if (parts.length == 2) {
                values.put(
                        URLDecoder.decode(parts[0], StandardCharsets.UTF_8),
                        URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
            }
        }
        return values;
    }

    private String idToken(String nonce) throws Exception {
        Instant now = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer("https://idp.example")
                .subject("alice")
                .audience("client-1")
                .claim("nonce", nonce)
                .claim("name", "Alice Zhang")
                .claim("email", "alice@hnu.edu.cn")
                .claim("employee_number", "T001")
                .claim("roles", List.of("student", "teacher"))
                .claim("department", "信息学院")
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(300)))
                .build();
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256)
                        .keyID("test-key")
                        .type(JOSEObjectType.JWT)
                        .build(),
                claims);
        jwt.sign(new RSASSASigner(rsaKey));
        return jwt.serialize();
    }

    private String pkceChallenge(String verifier) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(verifier.getBytes(StandardCharsets.UTF_8));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
    }

    private String sha256Hex(String value) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            hex.append(String.format("%02x", b));
        }
        return hex.toString();
    }

    private static final class TestOidcService extends OidcService {

        private final RSAKey key;

        private TestOidcService(
                OidcAuthRequestStore authRequests,
                RestClient.Builder builder,
                ObjectMapper objectMapper,
                RSAKey key
        ) {
            super(authRequests, builder, objectMapper);
            this.key = key;
        }

        @Override
        protected NimbusJwtDecoder idTokenDecoder(String jwksUri) {
            try {
                return NimbusJwtDecoder.withPublicKey(key.toRSAPublicKey()).build();
            } catch (Exception exception) {
                throw new IllegalStateException(exception);
            }
        }
    }
}