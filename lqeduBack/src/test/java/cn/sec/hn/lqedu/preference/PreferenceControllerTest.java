package cn.sec.hn.lqedu.preference;

import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.ApiExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 偏好接口 HTTP 层测试。
 *
 * <p>服务层业务规则已由 {@link PreferenceServiceTest} 覆盖；此处只锁定 HTTP 契约：
 * 路径映射、{@code @RequestBody(required = false)} 的空体行为，以及
 * {@link ApiException} 经 {@link ApiExceptionHandler} 映射出的状态码与中文提示。
 */
class PreferenceControllerTest {

    private final PreferenceService service = mock(PreferenceService.class);
    private MockMvc mockMvc;

    private final UUID studentId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new PreferenceController(service))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    private static PreferenceResponse sampleResponse() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("notify.course", Boolean.TRUE);
        values.put("privacy.profileVisibility", "SCHOOL");
        return new PreferenceResponse(values, List.of("邮件通道未接入"));
    }

    @Test
    void getPreferences_returnsFullView() throws Exception {
        when(service.getPreferences(studentId)).thenReturn(sampleResponse());

        mockMvc.perform(get("/api/admin/students/{studentId}/preferences", studentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.preferences['notify.course']").value(true))
                .andExpect(jsonPath("$.preferences['privacy.profileVisibility']").value("SCHOOL"))
                .andExpect(jsonPath("$.notIntegrated[0]").value("邮件通道未接入"));
    }

    @Test
    void getPreferences_forUnknownUser_returns404() throws Exception {
        when(service.getPreferences(studentId))
                .thenThrow(new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));

        mockMvc.perform(get("/api/admin/students/{studentId}/preferences", studentId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("用户不存在。"));
    }

    @Test
    void updatePreferences_withBody_passesPayloadToService() throws Exception {
        when(service.updatePreferences(eq(studentId), anyMap())).thenReturn(sampleResponse());

        mockMvc.perform(put("/api/admin/students/{studentId}/preferences", studentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preferences\":{\"notify.course\":false}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.preferences['notify.course']").value(true));
    }

    /** 空请求体不得变成 500：控制器声明 required = false，交由服务层给出 400 中文提示。 */
    @Test
    void updatePreferences_withoutBody_returns400() throws Exception {
        when(service.updatePreferences(eq(studentId), isNull()))
                .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "没有需要保存的偏好设置。"));

        mockMvc.perform(put("/api/admin/students/{studentId}/preferences", studentId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("没有需要保存的偏好设置。"));

        verify(service).updatePreferences(eq(studentId), isNull());
    }

    @Test
    void updatePreferences_withUnknownKey_returns400() throws Exception {
        when(service.updatePreferences(eq(studentId), anyMap()))
                .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "未知的偏好项：notify.unknown。"));

        mockMvc.perform(put("/api/admin/students/{studentId}/preferences", studentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preferences\":{\"notify.unknown\":true}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("未知的偏好项：notify.unknown。"));
    }

    /** 非法 UUID 路径参数应是 400（参数问题），而不是 500（服务端故障）。 */
    @Test
    void getPreferences_withMalformedStudentId_returns400() throws Exception {
        mockMvc.perform(get("/api/admin/students/not-a-uuid/preferences"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("请求参数 studentId 不合法。"));
    }

    /** 非法 JSON 请求体应是 400，而不是 500。 */
    @Test
    void updatePreferences_withMalformedBody_returns400() throws Exception {
        mockMvc.perform(put("/api/admin/students/{studentId}/preferences", studentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preferences\":"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("请求体格式不合法。"));
    }
}
