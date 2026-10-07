package cn.sec.hn.lqedu.iam;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 两步验证接口 HTTP 层契约测试（P1-20）。
 *
 * <p>集成测试 {@link TwoFactorDbIT} 直连 Service（真实 PG），浏览器冒烟对的是假后端；
 * BFF 依赖的 HTTP 契约（路径、字段名、状态码、机器码）在这里钉住：
 * ① 状态 200 + 四个字段；② 登记 200 且包含 otpauth 链接；③ 确认透传验证码并回备用码；
 * ④ 关闭 204；⑤ ApiException 的 code 字段真实序列化（BFF 分支判定的依据）。
 */
class TwoFactorControllerTest {

    private static final UUID USER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    private final TwoFactorService service = mock(TwoFactorService.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new TwoFactorController(service))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void status_returnsContractFields() throws Exception {
        when(service.status(USER_ID)).thenReturn(new TwoFactorStatusResponse(
                true, false, OffsetDateTime.parse("2026-10-07T08:00:00Z"), 7));

        mockMvc.perform(get("/api/admin/iam/users/{id}/two-factor", USER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.pending").value(false))
                .andExpect(jsonPath("$.enabledAt").value("2026-10-07T08:00:00Z"))
                .andExpect(jsonPath("$.backupCodesRemaining").value(7));
    }

    @Test
    void status_missingUserReturns404WithMessage() throws Exception {
        when(service.status(USER_ID)).thenThrow(new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));

        mockMvc.perform(get("/api/admin/iam/users/{id}/two-factor", USER_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("用户不存在。"));
    }

    @Test
    void enroll_returnsSecretAndOtpauthUri() throws Exception {
        when(service.enroll(USER_ID)).thenReturn(new TwoFactorEnrollResponse(
                "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ",
                "otpauth://totp/LiQi-AI-EDU%3Astu-01?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ&issuer=LiQi-AI-EDU&algorithm=SHA1&digits=6&period=30",
                "LiQi-AI-EDU", "stu-01", 6, 30, "SHA1"));

        mockMvc.perform(post("/api/admin/iam/users/{id}/two-factor/enroll", USER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.secret").value("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"))
                .andExpect(jsonPath("$.otpauthUri").value(org.hamcrest.Matchers.startsWith("otpauth://totp/")))
                .andExpect(jsonPath("$.accountName").value("stu-01"))
                .andExpect(jsonPath("$.digits").value(6))
                .andExpect(jsonPath("$.period").value(30));
    }

    @Test
    void confirm_passesCodeThroughAndReturnsBackupCodes() throws Exception {
        when(service.confirm(eq(USER_ID), eq("123456"))).thenReturn(new TwoFactorConfirmResponse(
                List.of("ABCDEFGHJK", "JKLMNPQRST"),
                OffsetDateTime.parse("2026-10-07T08:00:00Z")));

        mockMvc.perform(post("/api/admin/iam/users/{id}/two-factor/confirm", USER_ID)
                        .contentType(APPLICATION_JSON)
                        .content("{\"code\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.backupCodes.length()").value(2))
                .andExpect(jsonPath("$.backupCodes[0]").value("ABCDEFGHJK"))
                .andExpect(jsonPath("$.enabledAt").value("2026-10-07T08:00:00Z"));

        verify(service).confirm(USER_ID, "123456");
    }

    @Test
    void confirm_badCodeReturns400WithMachineCode() throws Exception {
        when(service.confirm(eq(USER_ID), any()))
                .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "验证码无效或已过期，请核对设备时间后重试。"));

        mockMvc.perform(post("/api/admin/iam/users/{id}/two-factor/confirm", USER_ID)
                        .contentType(APPLICATION_JSON)
                        .content("{\"code\":\"000000\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("验证码无效或已过期，请核对设备时间后重试。"));
    }

    @Test
    void disable_returns204AndPassesCode() throws Exception {
        mockMvc.perform(post("/api/admin/iam/users/{id}/two-factor/disable", USER_ID)
                        .contentType(APPLICATION_JSON)
                        .content("{\"code\":\"abcde-fghjk\"}"))
                .andExpect(status().isNoContent());

        verify(service).disable(USER_ID, "abcde-fghjk");
    }

    @Test
    void disable_lockedReturns400WithMachineCode() throws Exception {
        doThrow(new ApiException(HttpStatus.BAD_REQUEST, "TWO_FACTOR_LOCKED", "验证码错误次数过多，请稍后再试。"))
                .when(service).disable(eq(USER_ID), any());

        mockMvc.perform(post("/api/admin/iam/users/{id}/two-factor/disable", USER_ID)
                        .contentType(APPLICATION_JSON)
                        .content("{\"code\":\"123456\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TWO_FACTOR_LOCKED"))
                .andExpect(jsonPath("$.message").value("验证码错误次数过多，请稍后再试。"));
    }
}