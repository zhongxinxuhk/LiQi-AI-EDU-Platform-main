package cn.sec.hn.lqedu.contract;

import cn.sec.hn.lqedu.audit.AuditLogService;
import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.common.error.ApiExceptionHandler;
import cn.sec.hn.lqedu.iam.EmailVerificationService;
import cn.sec.hn.lqedu.iam.FeishuService;
import cn.sec.hn.lqedu.iam.IamController;
import cn.sec.hn.lqedu.iam.IamService;
import cn.sec.hn.lqedu.common.dto.IdentityResponse;
import cn.sec.hn.lqedu.iam.SmtpMailService;
import cn.sec.hn.lqedu.iam.TodayCampusService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * IamController 行为契约基线 [TD-7.1 / ACR 基线]。
 *
 * <p>只钉接口行为（状态码、响应字段、审计副作用），不启动 Spring 上下文、不连数据库。
 */
class IamControllerContractTest {

    private IamService iamService;
    private AuditLogService auditLogService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        iamService = mock(IamService.class);
        FeishuService feishuService = mock(FeishuService.class);
        TodayCampusService todayCampusService = mock(TodayCampusService.class);
        SmtpMailService smtpMailService = mock(SmtpMailService.class);
        EmailVerificationService emailVerificationService = mock(EmailVerificationService.class);
        auditLogService = mock(AuditLogService.class);

        IamController controller = new IamController(
                iamService, feishuService, todayCampusService,
                smtpMailService, emailVerificationService, auditLogService);

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("密码登录成功：200 且返回身份字段")
    void passwordLoginReturnsIdentity() throws Exception {
        UUID userId = UUID.randomUUID();
        when(iamService.passwordLogin(any())).thenReturn(new IdentityResponse(
                userId, "alice", List.of(), List.of(), null, "ACTIVE", false, true));

        mockMvc.perform(post("/api/auth/password-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\",\"password\":\"secret\"}"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.rootAdmin").value(false));

        verify(auditLogService).recordLogin(
                any(IdentityResponse.class), eq("密码登录"), eq(true),
                nullable(String.class), eq("alice"), any());
    }

    @Test
    @DisplayName("密码登录失败：401 且记录失败审计")
    void passwordLoginFailureReturns401() throws Exception {
        when(iamService.passwordLogin(any()))
                .thenThrow(new ApiException(HttpStatus.UNAUTHORIZED, "用户名或密码错误。"));

        mockMvc.perform(post("/api/auth/password-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\",\"password\":\"bad\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("用户名或密码错误。"));

        verify(auditLogService).recordLoginFailure(
                eq("密码登录"), eq("alice"), eq("用户名或密码错误。"), any());
    }

    @Test
    @DisplayName("未预期异常：500 且不泄露内部细节")
    void unexpectedExceptionReturns500() throws Exception {
        when(iamService.passwordLogin(any())).thenThrow(new IllegalStateException("db down"));

        mockMvc.perform(post("/api/auth/password-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\",\"password\":\"secret\"}"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("服务异常，请稍后重试。"));
    }

    @Test
    @DisplayName("认证健康检查：204 无响应体")
    void healthReturns204() throws Exception {
        mockMvc.perform(get("/api/auth/health"))
                .andExpect(status().isNoContent());

        verifyNoInteractions(iamService);
    }
}