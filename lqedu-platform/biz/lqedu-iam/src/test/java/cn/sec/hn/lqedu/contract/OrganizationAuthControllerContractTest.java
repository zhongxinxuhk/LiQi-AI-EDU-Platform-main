package cn.sec.hn.lqedu.contract;

import cn.sec.hn.lqedu.audit.AuditLogService;
import cn.sec.hn.lqedu.common.dto.IdentityResponse;
import cn.sec.hn.lqedu.iam.IdpAuthorizationResponse;
import cn.sec.hn.lqedu.iam.IdpAuthorizeRequest;
import cn.sec.hn.lqedu.iam.IdpCallbackRequest;
import cn.sec.hn.lqedu.iam.OrganizationAuthController;
import cn.sec.hn.lqedu.iam.OrganizationAuthService;
import cn.sec.hn.lqedu.iam.OrganizationAuthView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrganizationAuthControllerContractTest {

    private OrganizationAuthService authService;
    private AuditLogService auditLogService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        authService = mock(OrganizationAuthService.class);
        auditLogService = mock(AuditLogService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new OrganizationAuthController(authService, auditLogService))
                .build();
    }

    @Test
    void listsOrganizationsWithoutSecrets() throws Exception {
        UUID organizationId = UUID.randomUUID();
        UUID idpId = UUID.randomUUID();
        when(authService.listOrganizations()).thenReturn(List.of(new OrganizationAuthView(
                organizationId, "hnu", "湖南大学", "湖大",
                List.of(new OrganizationAuthView.IdpOption(
                        idpId, "console-idp", "飞书主应用", "FEISHU", "REDIRECT", 10, true)))));

        mockMvc.perform(get("/api/auth/organizations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("hnu"))
                .andExpect(jsonPath("$[0].idps[0].id").value(idpId.toString()))
                .andExpect(jsonPath("$[0].idps[0].secret").doesNotExist());
    }

    @Test
    void resolvesOrganizationByEmailDomain() throws Exception {
        when(authService.resolveByEmail("student@hnu.edu.cn"))
                .thenReturn(Optional.of(new OrganizationAuthView(
                        UUID.randomUUID(), "hnu", "湖南大学", null, List.of())));

        mockMvc.perform(get("/api/auth/organizations/resolve")
                        .param("email", "student@hnu.edu.cn"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("hnu"));

        when(authService.resolveByEmail("student@unknown.edu.cn")).thenReturn(Optional.empty());
        mockMvc.perform(get("/api/auth/organizations/resolve")
                        .param("email", "student@unknown.edu.cn"))
                .andExpect(status().isNotFound());
    }

    @Test
    void authorizesAndCallbacksWithOrgCodeAndIdpId() throws Exception {
        UUID idpId = UUID.randomUUID();
        when(authService.authorize(any(IdpAuthorizeRequest.class)))
                .thenReturn(new IdpAuthorizationResponse("https://accounts.feishu.cn/authorize?x=1", "REDIRECT"));
        when(authService.callback(any(IdpCallbackRequest.class))).thenReturn(new IdentityResponse(
                UUID.randomUUID(), "hnu_alice", List.of(), List.of(), null, "ACTIVE", false, false));

        mockMvc.perform(post("/api/auth/authorize")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orgCode\":\"hnu\",\"idpId\":\"" + idpId
                                + "\",\"redirectUri\":\"https://edu.example/callback\",\"state\":\"s1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authorizationUrl").isNotEmpty())
                .andExpect(jsonPath("$.mode").value("REDIRECT"));

        mockMvc.perform(post("/api/auth/callback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orgCode\":\"hnu\",\"idpId\":\"" + idpId
                                + "\",\"code\":\"one-time\",\"state\":\"s1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("hnu_alice"));

        verify(auditLogService).recordLogin(any(IdentityResponse.class), eq("身份源登录"),
                eq(true), eq(null), any(), any());
    }
}