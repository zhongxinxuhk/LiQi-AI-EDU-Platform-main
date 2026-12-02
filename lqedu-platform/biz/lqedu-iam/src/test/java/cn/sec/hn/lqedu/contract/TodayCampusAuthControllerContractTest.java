package cn.sec.hn.lqedu.contract;

import cn.sec.hn.lqedu.audit.AuditLogService;
import cn.sec.hn.lqedu.common.dto.IdentityResponse;
import cn.sec.hn.lqedu.iam.AuthenticatedIdentity;
import cn.sec.hn.lqedu.iam.ExternalIdentityLoginService;
import cn.sec.hn.lqedu.iam.IdpContext;
import cn.sec.hn.lqedu.iam.IdpResolver;
import cn.sec.hn.lqedu.iam.IamRepository;
import cn.sec.hn.lqedu.iam.OrganizationAuthController;
import cn.sec.hn.lqedu.iam.OrganizationAuthService;
import cn.sec.hn.lqedu.iam.TodayCampusService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 今日校园适配器契约：新入口只传 orgCode + idpId，协议适配后统一走 ExternalIdentityLoginService。
 */
class TodayCampusAuthControllerContractTest {

    private final UUID organizationId = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private final UUID idpId = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private final String redirectUri = "https://edu.example/callback";

    private MockRestServiceServer server;
    private ExternalIdentityLoginService loginService;
    private AuditLogService auditLogService;
    private MockMvc mockMvc;
    private IdpContext idp;

    @BeforeEach
    void setUp() {
        IamRepository repository = mock(IamRepository.class);
        IdpResolver idpResolver = mock(IdpResolver.class);
        loginService = mock(ExternalIdentityLoginService.class);
        auditLogService = mock(AuditLogService.class);
        idp = new IdpContext(
                organizationId, "hnu", "湖南大学", idpId, "console-idp",
                "今日校园", "TODAY_CAMPUS", "REDIRECT",
                "https://api.campushoy.com", "app-key", "app-secret",
                Map.of("redirectUri", redirectUri, "scopes", "basic_info"));
        when(idpResolver.requireActive("hnu", idpId.toString())).thenReturn(idp);

        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        TodayCampusService todayCampusService = new TodayCampusService(
                repository, idpResolver, loginService, builder, new ObjectMapper());
        OrganizationAuthService authService = new OrganizationAuthService(
                mock(JdbcTemplate.class), idpResolver, loginService, List.of(todayCampusService));
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new OrganizationAuthController(authService, auditLogService))
                .build();
    }

    @Test
    void authorizeBuildsTodayCampusUrlFromIdp() throws Exception {
        mockMvc.perform(post("/api/auth/authorize")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orgCode\":\"hnu\",\"idpId\":\"" + idpId
                                + "\",\"redirectUri\":\"" + redirectUri + "\",\"state\":\"s1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("REDIRECT"))
                .andExpect(jsonPath("$.authorizationUrl", containsString("client_id=app-key")))
                .andExpect(jsonPath("$.authorizationUrl", containsString("state=s1")))
                .andExpect(jsonPath("$.authorizationUrl", containsString("scope=basic_info")));
    }

    @Test
    void callbackAuthenticatesAndDelegatesPersistenceToExternalIdentityLoginService() throws Exception {
        server.expect(requestTo("https://api.campushoy.com/connect/oauth2/token"
                        + "?grant_type=authorization_code&client_id=app-key&client_secret=app-secret"
                        + "&code=code-1&redirect_uri=https%3A%2F%2Fedu.example%2Fcallback"))
                .andRespond(withSuccess("{\"access_token\":\"token-1\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.campushoy.com/user/basic_info?access_token=token-1"))
                .andRespond(withSuccess("""
                        {"openid":"openid-1","nickname":"张三","user_avatar":"https://img.example/a.png"}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.campushoy.com/user/campus/get_user_info?access_token=token-1"))
                .andRespond(withSuccess("""
                        {"campus_user_id":"campus-user-1","tenant_code":"hnu","campus_id":"20240001",
                         "user_name":"张三","user_type":"2","user_depart":"信息学院","user_major":"软件工程",
                         "tenant_name":"湖南大学","user_grade":"2024","user_class":"1班"}
                        """, MediaType.APPLICATION_JSON));

        UUID userId = UUID.randomUUID();
        when(loginService.login(eq(idp), any())).thenReturn(new IdentityResponse(
                userId, "hnu_20240001", List.of(), List.of(), null, "ACTIVE", false, false));

        mockMvc.perform(post("/api/auth/callback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orgCode\":\"hnu\",\"idpId\":\"" + idpId
                                + "\",\"code\":\"code-1\",\"state\":\"s1\",\"redirectUri\":\""
                                + redirectUri + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("hnu_20240001"));

        ArgumentCaptor<AuthenticatedIdentity> identity = ArgumentCaptor.forClass(AuthenticatedIdentity.class);
        verify(loginService).login(eq(idp), identity.capture());
        assertThat(identity.getValue().provider()).isEqualTo("today-campus");
        assertThat(identity.getValue().externalSubjectId()).isEqualTo("campus-user-1");
        assertThat(identity.getValue().tenantKey()).isEqualTo("hnu");
        assertThat(identity.getValue().employeeNo()).isEqualTo("20240001");
        assertThat(identity.getValue().usernameSeed()).isEqualTo("20240001");
        assertThat(identity.getValue().role().name()).isEqualTo("teacher");
        assertThat(identity.getValue().displayLabel()).isEqualTo("今日校园（教师）");
        verify(auditLogService).recordLogin(any(IdentityResponse.class), eq("身份源登录"),
                eq(true), eq(null), eq("hnu/" + idpId), any());
        server.verify();
    }
}