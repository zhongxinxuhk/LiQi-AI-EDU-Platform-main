package cn.sec.hn.lqedu.schedule;

import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.ApiExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 课表接口 HTTP 层测试。
 *
 * <p>重点锁定两件事：① 未传 {@code week} 时控制器必须以 {@code null} 下传，
 * 不得替服务层「猜」一个当前周次（教学周历未接入，猜即造假）；
 * ② {@code ApiException} 的状态码与中文提示正确透出。
 */
class ScheduleControllerTest {

    private final ScheduleService service = mock(ScheduleService.class);
    private MockMvc mockMvc;

    private final UUID studentId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ScheduleController(service))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    private static ScheduleSlotResponse slot() {
        return new ScheduleSlotResponse(UUID.randomUUID(), UUID.randomUUID(), "AI101", "深度学习",
                null, null, null, null, 1, 1, "A-101", 1, 16);
    }

    @Test
    void studentSchedule_withoutWeek_passesNullAndReturnsAllSlots() throws Exception {
        when(service.studentSchedule(eq(studentId), isNull()))
                .thenReturn(new StudentScheduleResponse(studentId, null, List.of(slot()),
                        List.of("教学周历（学期起止日期）：未维护")));

        mockMvc.perform(get("/api/admin/students/{studentId}/schedule", studentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.week").value(nullValue()))
                .andExpect(jsonPath("$.slots[0].courseName").value("深度学习"))
                .andExpect(jsonPath("$.slots[0].className").value(nullValue()))
                .andExpect(jsonPath("$.slots[0].teacherName").value(nullValue()))
                .andExpect(jsonPath("$.notIntegrated[0]").value("教学周历（学期起止日期）：未维护"));

        // 控制器不得自行推导当前周次
        verify(service).studentSchedule(eq(studentId), isNull());
    }

    @Test
    void studentSchedule_withWeek_passesWeekThrough() throws Exception {
        when(service.studentSchedule(eq(studentId), eq(3)))
                .thenReturn(new StudentScheduleResponse(studentId, 3, List.of(slot()), List.of()));

        mockMvc.perform(get("/api/admin/students/{studentId}/schedule", studentId).param("week", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.week").value(3))
                .andExpect(jsonPath("$.slots[0].weekday").value(1));

        verify(service).studentSchedule(eq(studentId), eq(3));
    }

    @Test
    void studentSchedule_whenWeekOutOfRange_returns400() throws Exception {
        when(service.studentSchedule(eq(studentId), eq(99)))
                .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "教学周次需在 1 - 30 之间。"));

        mockMvc.perform(get("/api/admin/students/{studentId}/schedule", studentId).param("week", "99"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("教学周次需在 1 - 30 之间。"));
    }

    @Test
    void studentSchedule_forNonStudent_returns404() throws Exception {
        when(service.studentSchedule(eq(studentId), isNull()))
                .thenThrow(new ApiException(HttpStatus.NOT_FOUND, "该用户不是学生，无法查看课表。"));

        mockMvc.perform(get("/api/admin/students/{studentId}/schedule", studentId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("该用户不是学生，无法查看课表。"));
    }

    /** 非法周次（非数字）属参数问题，返回 400；若变成 500 说明被兜底处理器吞掉了。 */
    @Test
    void studentSchedule_withNonNumericWeek_returns400() throws Exception {
        mockMvc.perform(get("/api/admin/students/{studentId}/schedule", studentId).param("week", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("请求参数 week 不合法。"));
    }
}
