package cn.sec.hn.lqedu.contract;

import cn.sec.hn.lqedu.audit.AuditLogService;
import cn.sec.hn.lqedu.common.dto.IdentityResponse;
import cn.sec.hn.lqedu.common.error.ApiExceptionHandler;
import cn.sec.hn.lqedu.iam.AuthenticatedIdentity;
import cn.sec.hn.lqedu.iam.ExternalIdentityLoginService;
import cn.sec.hn.lqedu.iam.IdpCallbackRequest;
import cn.sec.hn.lqedu.iam.IdpContext;
import cn.sec.hn.lqedu.iam.IdpResolver;
import cn.sec.hn.lqedu.iam.LdapClient;
import cn.sec.hn.lqedu.iam.LdapService;
import cn.sec.hn.lqedu.iam.OrganizationAuthController;
import cn.sec.hn.lqedu.iam.OrganizationAuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * LDAP FORM 登录契约：授权只返回 FORM 模式，不产生跳转；回调必须提交
 * 用户名/口令，绑定成功后按目录属性映射身份，失败时不暴露账号是否存在。
 */
class LdapAuthControllerContractTest {

    private static final UUID ORGANIZATION_ID =
            UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID IDP_ID =
            UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private static final String PASSWORD = "ldap-secret";

    private IdpResolver idpResolver;
    private ExternalIdentityLoginService loginService;
    private AuditLogService auditLogService;
    private FakeLdapClient ldapClient;
    private MockMvc mockMvc;
    private IdpContext idp;

    @BeforeEach
    void setUp() {
        idpResolver = mock(IdpResolver.class);
        loginService = mock(ExternalIdentityLoginService.class);
        auditLogService = mock(AuditLogService.class);
        ldapClient = new FakeLdapClient();
        idp = idp(Map.of(
                "userBaseDn", "ou=people,dc=example,dc=com",
                "userFilter", "(uid={username})",
                "roleAttribute", "memberOf",
                "teacherRoleValues", "teacher,staff",
                "adminRoleValues", "admin"));
        when(idpResolver.requireActive("hnu", IDP_ID.toString())).thenReturn(idp);
        when(loginService.login(any(), any())).thenReturn(new IdentityResponse(
                UUID.randomUUID(), "hnu_alice", List.of(), List.of(),
                null, "ACTIVE", false, false));

        LdapService ldapService = new LdapService(ldapClient);
        OrganizationAuthService authService = new OrganizationAuthService(
                mock(JdbcTemplate.class), idpResolver, loginService, List.of(ldapService));
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new OrganizationAuthController(authService, auditLogService))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void authorizeReturnsFormModeWithoutRedirectUrl() throws Exception {
        mockMvc.perform(post("/api/auth/authorize")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orgCode":"hnu","idpId":"%s",
                                 "redirectUri":"https://edu.example/ldap/callback","state":"s1"}
                                """.formatted(IDP_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("FORM"))
                .andExpect(jsonPath("$.authorizationUrl").value(nullValue()));

        assertThat(ldapClient.username).isNull();
    }

    @Test
    void callbackBindsAndMapsDirectoryAttributes() throws Exception {
        ldapClient.result = new LdapClient.LdapUser(
                "uid=alice,ou=people,dc=example,dc=com",
                Map.of(
                        "entryUUID", List.of("2f1c7e4a-4bc9-4a1f-8f0a-0d8f4f3a1b2c"),
                        "uid", List.of("alice"),
                        "displayName", List.of("Alice Zhang"),
                        "mail", List.of("alice@example.edu.cn"),
                        "employeeNumber", List.of("T10086"),
                        "department", List.of("计算机学院"),
                        "memberOf", List.of("cn=teachers,ou=groups,dc=example,dc=com")));

        mockMvc.perform(post("/api/auth/callback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orgCode":"hnu","idpId":"%s","username":"alice",
                                 "password":"%s","state":"s1"}
                                """.formatted(IDP_ID, PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("hnu_alice"));

        assertThat(ldapClient.username).isEqualTo("alice");
        assertThat(ldapClient.password).isEqualTo(PASSWORD);
        assertThat(ldapClient.settings.endpoint()).isEqualTo(URI.create("ldap://ldap.example.edu:389"));
        assertThat(ldapClient.settings.bindDn()).isEqualTo("cn=admin,dc=example,dc=com");
        assertThat(ldapClient.settings.bindPassword()).isEqualTo("bind-secret");
        assertThat(ldapClient.settings.userFilter()).isEqualTo("(uid={username})");

        ArgumentCaptor<AuthenticatedIdentity> identity =
                ArgumentCaptor.forClass(AuthenticatedIdentity.class);
        verify(loginService).login(eq(idp), identity.capture());
        assertThat(identity.getValue().provider()).isEqualTo("ldap");
        assertThat(identity.getValue().externalSubjectId())
                .isEqualTo("2f1c7e4a-4bc9-4a1f-8f0a-0d8f4f3a1b2c");
        assertThat(identity.getValue().employeeNo()).isEqualTo("T10086");
        assertThat(identity.getValue().displayName()).isEqualTo("Alice Zhang");
        assertThat(identity.getValue().email()).isEqualTo("alice@example.edu.cn");
        assertThat(identity.getValue().role().name()).isEqualTo("teacher");
        assertThat(identity.getValue().displayLabel()).isEqualTo("LDAP");
        assertThat(identity.getValue().rawProfile())
                .containsEntry("dn", "uid=alice,ou=people,dc=example,dc=com");
        assertThat(identity.getValue().rawProfile()).doesNotContainKey("userPassword");

        verify(auditLogService).recordLogin(any(IdentityResponse.class), eq("身份源登录"),
                eq(true), eq(null), any(), any());
    }

    @Test
    void wrongPasswordIsRejectedWithoutCreatingAnAccount() throws Exception {
        ldapClient.failure = new LdapClient.LdapAuthenticationException();

        mockMvc.perform(post("/api/auth/callback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orgCode":"hnu","idpId":"%s","username":"alice",
                                 "password":"wrong","state":"s1"}
                                """.formatted(IDP_ID)))
                .andExpect(status().isUnauthorized());

        verify(loginService, never()).login(any(), any());
        verify(auditLogService).recordLoginFailure(
                eq("身份源登录"), eq("hnu/" + IDP_ID), eq("用户名或密码错误。"), any());
    }

    @Test
    void emptyPasswordNeverReachesDirectory() throws Exception {
        mockMvc.perform(post("/api/auth/callback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orgCode":"hnu","idpId":"%s","username":"alice",
                                 "password":"","state":"s1"}
                                """.formatted(IDP_ID)))
                .andExpect(status().isUnauthorized());

        assertThat(ldapClient.username).isNull();
        verify(loginService, never()).login(any(), any());
    }

    @Test
    void adminRoleMappingIsApplied() throws Exception {
        idp = idp(Map.of(
                "userBaseDn", "ou=people,dc=example,dc=com",
                "userFilter", "(uid={username})",
                "roleAttribute", "memberOf",
                "adminRoleValues", "platform-admin"));
        when(idpResolver.requireActive("hnu", IDP_ID.toString())).thenReturn(idp);
        ldapClient.result = new LdapClient.LdapUser(
                "uid=root,ou=people,dc=example,dc=com",
                Map.of(
                        "uid", List.of("root"),
                        "cn", List.of("Root"),
                        "memberOf", List.of("cn=platform-admin,ou=groups,dc=example,dc=com")));

        mockMvc.perform(post("/api/auth/callback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orgCode":"hnu","idpId":"%s","username":"root",
                                 "password":"%s","state":"s1"}
                                """.formatted(IDP_ID, PASSWORD)))
                .andExpect(status().isOk());

        ArgumentCaptor<AuthenticatedIdentity> identity =
                ArgumentCaptor.forClass(AuthenticatedIdentity.class);
        verify(loginService).login(eq(idp), identity.capture());
        assertThat(identity.getValue().role().name()).isEqualTo("admin");
    }

    @Test
    void redirectModeCannotUseLdapForm() throws Exception {
        idp = new IdpContext(ORGANIZATION_ID, "hnu", "湖南大学", IDP_ID,
                "console-idp", "LDAP", "LDAP", "REDIRECT",
                "ldap://ldap.example.edu:389", "cn=admin,dc=example,dc=com", "bind-secret",
                Map.of("userBaseDn", "ou=people,dc=example,dc=com",
                        "userFilter", "(uid={username})"));
        when(idpResolver.requireActive("hnu", IDP_ID.toString())).thenReturn(idp);

        mockMvc.perform(post("/api/auth/authorize")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orgCode":"hnu","idpId":"%s",
                                 "redirectUri":"https://edu.example/ldap/callback","state":"s1"}
                                """.formatted(IDP_ID)))
                .andExpect(status().isBadRequest());
    }

    private IdpContext idp(Map<String, Object> config) {
        return new IdpContext(
                ORGANIZATION_ID, "hnu", "湖南大学", IDP_ID, "console-idp",
                "校园 LDAP", "LDAP", "FORM",
                "ldap://ldap.example.edu:389",
                "cn=admin,dc=example,dc=com",
                "bind-secret",
                config
        );
    }

    private static final class FakeLdapClient implements LdapClient {

        private String username;
        private String password;
        private LdapSettings settings;
        private LdapUser result;
        private RuntimeException failure;

        @Override
        public LdapUser authenticate(LdapSettings settings, String username, char[] password) {
            this.settings = settings;
            this.username = username;
            this.password = new String(password);
            if (failure != null) {
                throw failure;
            }
            if (result == null) {
                return new LdapUser("uid=" + username + ",ou=people,dc=example,dc=com",
                        Map.of("uid", List.of(username)));
            }
            return result;
        }
    }
}