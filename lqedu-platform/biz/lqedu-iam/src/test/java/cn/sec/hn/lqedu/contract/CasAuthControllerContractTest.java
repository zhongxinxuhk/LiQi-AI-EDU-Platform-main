package cn.sec.hn.lqedu.contract;

import cn.sec.hn.lqedu.audit.AuditLogService;
import cn.sec.hn.lqedu.common.dto.IdentityResponse;
import cn.sec.hn.lqedu.iam.AuthenticatedIdentity;
import cn.sec.hn.lqedu.iam.CasService;
import cn.sec.hn.lqedu.iam.ExternalIdentityLoginService;
import cn.sec.hn.lqedu.iam.IdpContext;
import cn.sec.hn.lqedu.iam.IdpResolver;
import cn.sec.hn.lqedu.iam.OrganizationAuthController;
import cn.sec.hn.lqedu.iam.OrganizationAuthService;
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
 * CAS 适配器契约：授权地址携带 service，回调校验 ticket 后统一走 ExternalIdentityLoginService。
 */
class CasAuthControllerContractTest {

    private final UUID organizationId = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private final UUID idpId = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private final String redirectUri = "https://edu.example/callback";
    private final String service = redirectUri + "?state=s1";

    private MockRestServiceServer server;
    private ExternalIdentityLoginService loginService;
    private AuditLogService auditLogService;
    private MockMvc mockMvc;
    private IdpContext idp;

    @BeforeEach
    void setUp() {
        IdpResolver idpResolver = mock(IdpResolver.class);
        loginService = mock(ExternalIdentityLoginService.class);
        auditLogService = mock(AuditLogService.class);
        idp = new IdpContext(
                organizationId, "hnu", "湖南大学", idpId, "console-idp",
                "校园 CAS", "CAS", "REDIRECT",
                "https://cas.example.edu/cas", null, null,
                Map.of("roleAttribute", "role", "teacherRoleValues", "teacher,staff"));
        when(idpResolver.requireActive("hnu", idpId.toString())).thenReturn(idp);

        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        CasService casService = new CasService(builder);
        OrganizationAuthService authService = new OrganizationAuthService(
                mock(JdbcTemplate.class), idpResolver, loginService, List.of(casService));
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new OrganizationAuthController(authService, auditLogService))
                .build();
    }

    @Test
    void authorizeBuildsCasServiceRedirect() throws Exception {
        mockMvc.perform(post("/api/auth/authorize")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orgCode\":\"hnu\",\"idpId\":\"" + idpId
                                + "\",\"redirectUri\":\"" + redirectUri + "\",\"state\":\"s1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("REDIRECT"))
                .andExpect(jsonPath("$.authorizationUrl").value(
                        "https://cas.example.edu/cas/login?service="
                                + "https%3A%2F%2Fedu.example%2Fcallback%3Fstate%3Ds1"));
    }

    @Test
    void callbackValidatesTicketAndDelegatesPersistence() throws Exception {
        server.expect(requestTo("https://cas.example.edu/cas/serviceValidate?service="
                        + "https%3A%2F%2Fedu.example%2Fcallback%3Fstate%3Ds1&ticket=ST-1"))
                .andRespond(withSuccess("""
                        <?xml version="1.0" encoding="UTF-8"?>
                        <cas:serviceResponse xmlns:cas="http://www.yale.edu/tp/cas">
                          <cas:authenticationSuccess>
                            <cas:user>alice</cas:user>
                            <cas:attributes>
                              <cas:displayName>Alice Zhang</cas:displayName>
                              <cas:mail>alice@hnu.edu.cn</cas:mail>
                              <cas:employeeNumber>T001</cas:employeeNumber>
                              <cas:role>teacher</cas:role>
                              <cas:department>信息学院</cas:department>
                            </cas:attributes>
                          </cas:authenticationSuccess>
                        </cas:serviceResponse>
                        """, MediaType.APPLICATION_XML));

        UUID userId = UUID.randomUUID();
        when(loginService.login(eq(idp), any())).thenReturn(new IdentityResponse(
                userId, "hnu_T001", List.of(), List.of(), null, "ACTIVE", false, false));

        mockMvc.perform(post("/api/auth/callback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orgCode\":\"hnu\",\"idpId\":\"" + idpId
                                + "\",\"code\":\"ST-1\",\"state\":\"s1\",\"redirectUri\":\""
                                + redirectUri + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("hnu_T001"));

        ArgumentCaptor<AuthenticatedIdentity> identity = ArgumentCaptor.forClass(AuthenticatedIdentity.class);
        verify(loginService).login(eq(idp), identity.capture());
        assertThat(identity.getValue().provider()).isEqualTo("cas");
        assertThat(identity.getValue().externalSubjectId()).isEqualTo("alice");
        assertThat(identity.getValue().employeeNo()).isEqualTo("T001");
        assertThat(identity.getValue().usernameSeed()).isEqualTo("T001");
        assertThat(identity.getValue().displayName()).isEqualTo("Alice Zhang");
        assertThat(identity.getValue().email()).isEqualTo("alice@hnu.edu.cn");
        assertThat(identity.getValue().role().name()).isEqualTo("teacher");
        assertThat(identity.getValue().displayLabel()).isEqualTo("CAS");
        verify(auditLogService).recordLogin(any(IdentityResponse.class), eq("身份源登录"),
                eq(true), eq(null), eq("hnu/" + idpId), any());
        server.verify();
    }
}