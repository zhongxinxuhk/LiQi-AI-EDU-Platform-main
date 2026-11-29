package cn.sec.hn.lqedu.profile;

import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.ApiExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 个人中心接口 HTTP 层测试。
 *
 * <p>重点锁定：① 未接入能力随响应如实下发给前端；② {@code ApiException} 的状态码与
 * 中文提示正确透出；③ studentId 不是合法 UUID 时返回 400 而不是 500（
 * {@code ApiExceptionHandler} 对 {@code MethodArgumentTypeMismatchException} 的归一化）。
 */
class ProfileControllerTest {

    private final StudentProfileService service = mock(StudentProfileService.class);
    private MockMvc mockMvc;

    private final UUID studentId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ProfileController(service))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void studentProfileSummary_returnsAggregateBody() throws Exception {
        when(service.summary(eq(studentId))).thenReturn(new StudentProfileSummaryResponse(
                studentId,
                new ScoreSummaryResponse(new BigDecimal("87.50"), 2, 3, 5, 4, 1, 1, BigDecimal.ZERO),
                List.of(new CourseGradeResponse(UUID.randomUUID(), "AI101", "深度学习",
                        3, 3, new BigDecimal("90.00"))),
                List.of(new LearningEventResponse(UUID.randomUUID(), "ASSIGNMENT_SUBMITTED", "提交作业",
                        "ASSIGNMENT", UUID.randomUUID(), "第 8 章作业", UUID.randomUUID(), "深度学习", null)),
                List.of("学业绩点（GPA）：课程学分字段与绩点换算规则均未维护，无法计算，未接入"),
                List.of(new CourseExamGradeResponse(UUID.randomUUID(), "AI102", "机器学习", 1, BigDecimal.ZERO))));

        mockMvc.perform(get("/api/admin/students/{studentId}/profile/summary", studentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.score.averageScore").value(87.5))
                .andExpect(jsonPath("$.score.gradedCourseCount").value(2))
                .andExpect(jsonPath("$.score.pendingSubmissionCount").value(1))
                .andExpect(jsonPath("$.score.examGradedCount").value(1))
                .andExpect(jsonPath("$.score.examAverageScore").value(0))
                .andExpect(jsonPath("$.examGrades[0].courseName").value("机器学习"))
                .andExpect(jsonPath("$.grades[0].courseName").value("深度学习"))
                .andExpect(jsonPath("$.events[0].label").value("提交作业"))
                .andExpect(jsonPath("$.notIntegrated[0]")
                        .value("学业绩点（GPA）：课程学分字段与绩点换算规则均未维护，无法计算，未接入"));

        verify(service).summary(eq(studentId));
    }

    @Test
    void studentProfileSummary_forNonStudent_returns404() throws Exception {
        when(service.summary(eq(studentId)))
                .thenThrow(new ApiException(HttpStatus.NOT_FOUND, "该用户不是学生，无法查看学业档案。"));

        mockMvc.perform(get("/api/admin/students/{studentId}/profile/summary", studentId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("该用户不是学生，无法查看学业档案。"));
    }

    /** 非法 UUID 属参数问题，返回 400；若变成 500 说明被兜底处理器吞掉了。 */
    @Test
    void studentProfileSummary_withMalformedStudentId_returns400() throws Exception {
        mockMvc.perform(get("/api/admin/students/{studentId}/profile/summary", "not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("请求参数 studentId 不合法。"));
    }
}
