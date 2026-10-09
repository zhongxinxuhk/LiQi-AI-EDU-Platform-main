package cn.sec.hn.lqedu.auth;

import cn.sec.hn.lqedu.audit.AuditLogService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * legacy 模式（默认）回归：升级本批代码后，令牌能力必须整体休眠、行为与改造前一致。
 */
@SpringBootTest(properties = {
        "lqedu.middleware.verify-on-startup=false",
        "lqedu.security.credential-check.enabled=false",
        "spring.flyway.enabled=false",
        "spring.security.user.password=legacy-mode-test-only"
})
@AutoConfigureMockMvc
class AuthTokenLegacyModeTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthTokenService tokenService;

    @MockitoBean
    private AuthSessionStateService authSessionStateService;

    @MockitoBean
    private AuditLogService auditLogService;

    @Test
    void tokenFeatureIsDormantInLegacyMode() {
        assertThat(tokenService.enabled()).isFalse();
        assertThat(tokenService.mode()).isEqualTo(AuthMode.legacy);
    }

    @Test
    void refreshEndpointDeclaresLegacyModeInsteadOfPretendingNotFound() throws Exception {
        mockMvc.perform(post("/api/auth/token/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"probe\"}"))
                .andExpect(status().isNotImplemented())
                .andExpect(jsonPath("$.code").value("AUTH_MODE_LEGACY"));
    }

    @Test
    void bearerHeaderIsIgnoredAndRequestStaysUnauthenticated() throws Exception {
        mockMvc.perform(post("/api/admin/auth/session-guard")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer legacy-mode-must-ignore-this")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }
}
