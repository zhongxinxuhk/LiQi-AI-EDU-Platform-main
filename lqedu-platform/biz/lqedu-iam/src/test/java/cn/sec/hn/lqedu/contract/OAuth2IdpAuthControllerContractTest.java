package cn.sec.hn.lqedu.contract;

import cn.sec.hn.lqedu.audit.AuditLogService;
import cn.sec.hn.lqedu.common.dto.AuthRole;
import cn.sec.hn.lqedu.common.dto.IdentityResponse;
import cn.sec.hn.lqedu.iam.AlipayService;
import cn.sec.hn.lqedu.iam.AuthenticatedIdentity;
import cn.sec.hn.lqedu.iam.ChaoxingService;
import cn.sec.hn.lqedu.iam.DouyinService;
import cn.sec.hn.lqedu.iam.ExternalIdentityLoginService;
import cn.sec.hn.lqedu.iam.GiteeService;
import cn.sec.hn.lqedu.iam.GithubService;
import cn.sec.hn.lqedu.iam.IdpAuthenticator;
import cn.sec.hn.lqedu.iam.IdpContext;
import cn.sec.hn.lqedu.iam.IdpResolver;
import cn.sec.hn.lqedu.iam.ModelScopeService;
import cn.sec.hn.lqedu.iam.OrganizationAuthController;
import cn.sec.hn.lqedu.iam.OrganizationAuthService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 五个内置 OAuth2 渠道的登录契约：授权地址必须携带渠道要求的应用标识参数，
 * 回调必须完成 token 交换、用户信息读取，并把规范化的身份交给统一落库服务。
 */
class OAuth2IdpAuthControllerContractTest {

    private final UUID organizationId = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private final UUID idpId = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private final String redirectUri = "https://edu.example/oauth/callback";
    private final ObjectMapper objectMapper = new ObjectMapper();

    private MockRestServiceServer server;
    private ExternalIdentityLoginService loginService;
    private AuditLogService auditLogService;
    private MockMvc mockMvc;
    private IdpContext currentIdp;
    private ChaoxingService chaoxingService;

    @BeforeEach
    void setUp() {
        IdpResolver idpResolver = mock(IdpResolver.class);
        loginService = mock(ExternalIdentityLoginService.class);
        auditLogService = mock(AuditLogService.class);
        when(idpResolver.requireActive(anyString(), anyString()))
                .thenAnswer(invocation -> currentIdp);

        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        chaoxingService = new ChaoxingService(builder, objectMapper);
        List<IdpAuthenticator> adapters = List.of(
                new GithubService(builder, objectMapper),
                new GiteeService(builder, objectMapper),
                new DouyinService(builder, objectMapper),
                new AlipayService(builder, objectMapper),
                new ModelScopeService(builder, objectMapper),
                chaoxingService
        );
        OrganizationAuthService authService = new OrganizationAuthService(
                mock(JdbcTemplate.class), idpResolver, loginService, adapters);
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new OrganizationAuthController(authService, auditLogService))
                .build();
        when(loginService.login(any(), any())).thenReturn(new IdentityResponse(
                UUID.randomUUID(), "hnu_external", List.of(), List.of(),
                null, "ACTIVE", false, false));
    }

    @Test
    void githubAuthorizesWithClientIdAndReadsBearerUserInfo() throws Exception {
        currentIdp = idp("GITHUB", "gh-id", "gh-secret", Map.of());

        Map<String, String> query = authorize("state-gh");
        assertThat(query.get("client_id")).isEqualTo("gh-id");
        assertThat(query.get("scope")).isEqualTo("read:user user:email");
        assertThat(query.get("redirect_uri")).isEqualTo(redirectUri);
        assertThat(query.get("state")).isEqualTo("state-gh");

        server.expect(requestTo("https://github.com/login/oauth/access_token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("client_id=gh-id")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("code=code-gh")))
                .andRespond(withSuccess("""
                        {"access_token":"gh-access","token_type":"bearer"}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.github.com/user"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer gh-access"))
                .andExpect(header("User-Agent", "lqedu-iam"))
                .andRespond(withSuccess("""
                        {"id":42,"login":"octocat","name":"Octo Cat",
                         "email":"octo@example.com","avatar_url":"https://avatars.example/octo.png"}
                        """, MediaType.APPLICATION_JSON));

        callback("code-gh", "state-gh");

        AuthenticatedIdentity identity = capturedIdentity();
        assertThat(identity.provider()).isEqualTo("github");
        assertThat(identity.externalSubjectId()).isEqualTo("42");
        assertThat(identity.usernameSeed()).isEqualTo("octocat");
        assertThat(identity.displayName()).isEqualTo("Octo Cat");
        assertThat(identity.email()).isEqualTo("octo@example.com");
        assertThat(identity.displayLabel()).isEqualTo("GitHub");
        server.verify();
    }

    @Test
    void giteeUsesAccessTokenQueryAndDelegatesIdentity() throws Exception {
        currentIdp = idp("GITEE", "gitee-id", "gitee-secret", Map.of());

        Map<String, String> query = authorize("state-gitee");
        assertThat(query.get("client_id")).isEqualTo("gitee-id");
        assertThat(query.get("scope")).isEqualTo("user_info");

        String tokenUrl = "https://gitee.com/oauth/token"
                + "?grant_type=authorization_code&code=code-gitee&client_id=gitee-id"
                + "&redirect_uri=" + URLEncoder.encode(redirectUri, StandardCharsets.UTF_8)
                + "&client_secret=gitee-secret";
        server.expect(requestTo(URI.create(tokenUrl)))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"access_token":"gitee-access","token_type":"bearer"}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://gitee.com/api/v5/user?access_token=gitee-access"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"id":7,"login":"alice","name":"Alice Zhang",
                         "email":"alice@example.com","avatar_url":"https://gitee.example/alice.png"}
                        """, MediaType.APPLICATION_JSON));

        callback("code-gitee", "state-gitee");

        AuthenticatedIdentity identity = capturedIdentity();
        assertThat(identity.provider()).isEqualTo("gitee");
        assertThat(identity.externalSubjectId()).isEqualTo("7");
        assertThat(identity.displayName()).isEqualTo("Alice Zhang");
        assertThat(identity.displayLabel()).isEqualTo("Gitee");
        server.verify();
    }

    @Test
    void douyinUsesClientKeyJsonTokenAndOpenIdUserInfo() throws Exception {
        currentIdp = idp("DOUYIN", "dy-key", "dy-secret", Map.of());

        Map<String, String> query = authorize("state-douyin");
        assertThat(query.get("client_key")).isEqualTo("dy-key");
        assertThat(query.containsKey("client_id")).isFalse();
        assertThat(query.get("response_type")).isEqualTo("code");

        server.expect(requestTo("https://open.douyin.com/oauth/access_token/"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"client_key\":\"dy-key\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"code\":\"code-douyin\"")))
                .andRespond(withSuccess("""
                        {"data":{"access_token":"dy-access","open_id":"open-1",
                                  "union_id":"union-1","scope":"user_info"}}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://open.douyin.com/oauth/userinfo/?access_token=dy-access&open_id=open-1"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"data":{"open_id":"open-1","union_id":"union-1","nickname":"抖音用户",
                                  "avatar":"https://douyin.example/avatar.png","province":"湖南","city":"长沙"}}
                        """, MediaType.APPLICATION_JSON));

        callback("code-douyin", "state-douyin");

        AuthenticatedIdentity identity = capturedIdentity();
        assertThat(identity.provider()).isEqualTo("douyin");
        assertThat(identity.externalSubjectId()).isEqualTo("open-1");
        assertThat(identity.openId()).isEqualTo("open-1");
        assertThat(identity.unionId()).isEqualTo("union-1");
        assertThat(identity.displayName()).isEqualTo("抖音用户");
        assertThat(identity.departmentInfo()).isEqualTo("湖南 / 长沙");
        assertThat(identity.displayLabel()).isEqualTo("抖音");
        server.verify();
    }

    @Test
    void alipayUsesAppIdAndRsa2SignedGatewayRequests() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();
        String privateKey = Base64.getEncoder().encodeToString(keyPair.getPrivate().getEncoded());
        currentIdp = idp("ALIPAY", "2026000000000001", privateKey, Map.of());

        Map<String, String> query = authorize("state-alipay");
        assertThat(query.get("app_id")).isEqualTo("2026000000000001");
        assertThat(query.get("scope")).isEqualTo("auth_user");
        assertThat(query.containsKey("response_type")).isFalse();
        assertThat(query.containsKey("client_id")).isFalse();

        server.expect(requestTo("https://openapi.alipay.com/gateway.do"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "method=alipay.system.oauth.token")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "app_id=2026000000000001")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("sign=")))
                .andRespond(withSuccess("""
                        {"alipay_system_oauth_token_response":
                          {"access_token":"ali-access","user_id":"2088000000000001","expires_in":3600}}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://openapi.alipay.com/gateway.do"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "method=alipay.user.info.share")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "auth_token=ali-access")))
                .andRespond(withSuccess("""
                        {"alipay_user_info_share_response":
                          {"code":"10000","msg":"Success","user_id":"2088000000000001",
                           "nick_name":"支付宝用户","avatar":"https://alipay.example/avatar.png"}}
                        """, MediaType.APPLICATION_JSON));

        callback("code-alipay", "state-alipay");

        AuthenticatedIdentity identity = capturedIdentity();
        assertThat(identity.provider()).isEqualTo("alipay");
        assertThat(identity.externalSubjectId()).isEqualTo("2088000000000001");
        assertThat(identity.displayName()).isEqualTo("支付宝用户");
        assertThat(identity.avatarUrl()).isEqualTo("https://alipay.example/avatar.png");
        assertThat(identity.displayLabel()).isEqualTo("支付宝");
        server.verify();
    }

    @Test
    void modelScopeUsesBearerUserInfoAndNormalizesProfile() throws Exception {
        currentIdp = idp("MODELSCOPE", "ms-id", "ms-secret", Map.of());

        Map<String, String> query = authorize("state-ms");
        assertThat(query.get("client_id")).isEqualTo("ms-id");
        assertThat(query.get("scope")).isEqualTo("openid profile email");

        server.expect(requestTo("https://modelscope.cn/oauth/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("client_id=ms-id")))
                .andRespond(withSuccess("""
                        {"access_token":"ms-access","token_type":"Bearer"}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://modelscope.cn/api/v1/users/me"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer ms-access"))
                .andRespond(withSuccess("""
                        {"data":{"id":99,"username":"modeler","name":"Modeler",
                                 "email":"modeler@example.com","avatar_url":"https://modelscope.example/a.png"}}
                        """, MediaType.APPLICATION_JSON));

        callback("code-ms", "state-ms");

        AuthenticatedIdentity identity = capturedIdentity();
        assertThat(identity.provider()).isEqualTo("modelscope");
        assertThat(identity.externalSubjectId()).isEqualTo("99");
        assertThat(identity.usernameSeed()).isEqualTo("modeler");
        assertThat(identity.displayName()).isEqualTo("Modeler");
        assertThat(identity.displayLabel()).isEqualTo("魔搭社区");
        server.verify();
    }

    @Test
    void chaoxingUsesAppIdAppKeyAndBackSchoolRoleUserInfo() throws Exception {
        currentIdp = idp("CHAOXING", "cx-appid", "cx-appkey+1", Map.of("fid", "1385"));

        Map<String, String> query = authorize("1385");
        assertThat(query.get("appid")).isEqualTo("cx-appid");
        assertThat(query.get("response_type")).isEqualTo("code");
        assertThat(query.get("scope")).isEqualTo("snsapi_base");
        assertThat(query.get("state")).isEqualTo("1385");
        assertThat(query.get("redirect_uri")).isEqualTo(redirectUri);

        server.expect(requestTo("https://auth.chaoxing.com/sns/oauth2/access_token/v1.0"
                        + "?appid=cx-appid&secret=cx-appkey%2B1&code=code-cx&grant_type=authorization_code"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"access_token":"cx-token+raw","expires_time":"2026-12-31 18:00:00",
                         "refresh_token":"cx-refresh","openid":"cx-open-1","scope":"snsapi_base"}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://v1.chaoxing.com/backSchool/user/getUserByTokenNew"
                        + "?access_token=cx-token%2Braw&openid=cx-open-1&state=1385"
                        + "&expires_time=2026-12-31+18%3A00%3A00"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"status":true,"userInfo":{"uid":"21025027","name":"20240001",
                         "displayName":"张老师","fid":"1385","orgName":"湖南大学",
                         "role":[{"roleId":"2","roleName":"教师"}],"loginNames":["20240001"]}}
                        """, MediaType.APPLICATION_JSON));

        callback("code-cx", "1385");

        AuthenticatedIdentity identity = capturedIdentity();
        assertThat(identity.provider()).isEqualTo("chaoxing");
        assertThat(identity.externalSubjectId()).isEqualTo("21025027");
        assertThat(identity.openId()).isEqualTo("cx-open-1");
        assertThat(identity.usernameSeed()).isEqualTo("20240001");
        assertThat(identity.displayName()).isEqualTo("张老师");
        assertThat(identity.departmentInfo()).isEqualTo("湖南大学 / FID:1385");
        assertThat(identity.role()).isEqualTo(AuthRole.teacher);
        assertThat(identity.displayLabel()).isEqualTo("学习通");
        server.verify();
    }

    @Test
    void chaoxingSupportsPassportV2AndBasicAndRefreshTokens() throws Exception {
        currentIdp = idp("CHAOXING", "cx-app2", "cx-key2", Map.of(
                "userinfoUrl", "https://passport2-api.chaoxing.com/api/getUserinfoByTokenV2",
                "fid", "1385"));

        server.expect(requestTo("https://auth.chaoxing.com/sns/oauth2/access_token/v1.0"
                        + "?appid=cx-app2&secret=cx-key2&code=code-v2&grant_type=authorization_code"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"access_token":"tok-v2","expires_time":"2026-12-31 19:00:00",
                         "refresh_token":"ref-v2","openid":"uid-999","scope":"snsapi_base"}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://passport2-api.chaoxing.com/api/getUserinfoByTokenV2"
                        + "?uid=uid-999&access_token=tok-v2&appid=cx-app2"
                        + "&expireTime=2026-12-31+19%3A00%3A00&state=1385&scope=snsapi_base"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"result":1,"uid":12345,"realname":"李同学","studentcode":"20250101",
                         "schoolname":"测试大学","phone":"13800138000","email":"li@edu.cn"}
                        """, MediaType.APPLICATION_JSON));

        callback("code-v2", "1385");

        AuthenticatedIdentity identity = capturedIdentity();
        assertThat(identity.provider()).isEqualTo("chaoxing");
        assertThat(identity.externalSubjectId()).isEqualTo("12345");
        assertThat(identity.usernameSeed()).isEqualTo("20250101");
        assertThat(identity.displayName()).isEqualTo("李同学");
        assertThat(identity.mobile()).isEqualTo("13800138000");
        assertThat(identity.email()).isEqualTo("li@edu.cn");
        server.verify();
        server.reset();

        server.expect(requestTo("https://auth.chaoxing.com/sns/oauth2/refresh_token/v1.0"
                        + "?appid=cx-app2&grant_type=refresh_token&refresh_token=ref-v2"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"access_token":"tok-refreshed","expires_time":"2027-01-01 00:00:00",
                         "refresh_token":"ref-v3","openid":"uid-999","scope":"snsapi_base"}
                        """, MediaType.APPLICATION_JSON));
        ChaoxingService.RefreshedToken refreshed = chaoxingService.refreshAccessToken(currentIdp, "ref-v2");
        assertThat(refreshed.accessToken()).isEqualTo("tok-refreshed");
        server.verify();
        server.reset();

        server.expect(requestTo("https://v1.chaoxing.com/openInter/getAccessToken?appid=cx-app2&appkey=cx-key2"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"status":true,"data":{"access_token":"basic-tok-1","expire_time":"2026-12-31 20:00:00"}}
                        """, MediaType.APPLICATION_JSON));
        ChaoxingService.BasicAccessToken basic = chaoxingService.fetchBasicAccessToken(currentIdp);
        assertThat(basic.accessToken()).isEqualTo("basic-tok-1");
        assertThat(basic.expireTime()).isEqualTo("2026-12-31 20:00:00");
        server.verify();
    }

    private IdpContext idp(String type, String clientId, String secret, Map<String, Object> config) {
        return new IdpContext(
                organizationId,
                "hnu",
                "湖南大学",
                idpId,
                "console-" + type,
                type + " 登录",
                type,
                "REDIRECT",
                null,
                clientId,
                secret,
                config
        );
    }

    private Map<String, String> authorize(String state) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/authorize")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orgCode\":\"hnu\",\"idpId\":\"" + idpId
                                + "\",\"redirectUri\":\"" + redirectUri
                                + "\",\"state\":\"" + state + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return query(URI.create(body.path("authorizationUrl").asText()));
    }

    private void callback(String code, String state) throws Exception {
        mockMvc.perform(post("/api/auth/callback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orgCode\":\"hnu\",\"idpId\":\"" + idpId
                                + "\",\"code\":\"" + code + "\",\"state\":\"" + state
                                + "\",\"redirectUri\":\"" + redirectUri + "\"}"))
                .andExpect(status().isOk());
    }

    private AuthenticatedIdentity capturedIdentity() {
        ArgumentCaptor<AuthenticatedIdentity> captor =
                ArgumentCaptor.forClass(AuthenticatedIdentity.class);
        verify(loginService).login(eq(currentIdp), captor.capture());
        return captor.getValue();
    }

    private Map<String, String> query(URI uri) {
        Map<String, String> values = new LinkedHashMap<>();
        String raw = uri.getRawQuery();
        if (raw == null) {
            return values;
        }
        for (String pair : raw.split("&")) {
            String[] parts = pair.split("=", 2);
            if (parts.length == 2) {
                values.put(
                        URLDecoder.decode(parts[0], StandardCharsets.UTF_8),
                        URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
            }
        }
        return values;
    }
}
