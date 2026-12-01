package cn.sec.hn.lqedu.contract;

import cn.sec.hn.lqedu.academic.AcademicController;
import cn.sec.hn.lqedu.academic.AcademicService;
import cn.sec.hn.lqedu.academic.ClassPageResponse;
import cn.sec.hn.lqedu.academic.ClassResponse;
import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.common.error.ApiExceptionHandler;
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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * AcademicController 行为契约基线 [TD-7.1 / ACR 基线]。
 */
class AcademicControllerContractTest {

    private AcademicService academicService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        academicService = mock(AcademicService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new AcademicController(academicService))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("班级列表：200 且返回分页字段")
    void listClassesReturnsPage() throws Exception {
        when(academicService.listClasses(any(), any(), anyInt(), anyInt()))
                .thenReturn(new ClassPageResponse(List.of(), 0L, 1, 20));

        mockMvc.perform(get("/api/admin/academic/classes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.pageSize").value(20))
                .andExpect(jsonPath("$.items").isArray());
    }

    @Test
    @DisplayName("班级详情不存在：404 且返回业务文案")
    void getClassNotFoundReturns404() throws Exception {
        UUID classId = UUID.randomUUID();
        when(academicService.getClass(classId))
                .thenThrow(new ApiException(HttpStatus.NOT_FOUND, "班级不存在。"));

        mockMvc.perform(get("/api/admin/academic/classes/{id}", classId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("班级不存在。"));
    }

    @Test
    @DisplayName("创建班级：200 且回显名称")
    void createClassReturnsCreatedClass() throws Exception {
        UUID classId = UUID.randomUUID();
        when(academicService.createClass(any())).thenReturn(new ClassResponse(
                classId, null, null, null, "CS-2024-1", "软件工程 2024-1",
                "REGULAR", 2024, "JOIN01", true, "APPROVAL", "ACTIVE", 0L, 0L, 0L));

        mockMvc.perform(post("/api/admin/academic/classes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(classId.toString()))
                .andExpect(jsonPath("$.name").value("软件工程 2024-1"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }
}