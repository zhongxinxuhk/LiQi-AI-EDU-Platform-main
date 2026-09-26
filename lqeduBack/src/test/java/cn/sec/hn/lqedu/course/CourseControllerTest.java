package cn.sec.hn.lqedu.course;

import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.ApiExceptionHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CourseControllerTest {

    private final CourseService service = mock(CourseService.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private MockMvc mockMvc;

    private final UUID courseId = UUID.randomUUID();
    private final UUID teacherId = UUID.randomUUID();
    private final UUID studentId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new CourseController(service))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void listCourses_returnsPage() throws Exception {
        CourseResponse item = new CourseResponse(courseId, null, "AI101", "深度学习", "描述", "ACTIVE", null,
                OffsetDateTime.now(), OffsetDateTime.now(), 1, 2, 30, List.of(), List.of());
        when(service.listCourses(null, null, 1, 20))
                .thenReturn(new CoursePageResponse(List.of(item), 1, 1, 20));

        mockMvc.perform(get("/api/admin/courses"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("深度学习"));
    }

    @Test
    void createCourse_returnsCourse() throws Exception {
        CourseResponse item = new CourseResponse(courseId, null, "AI101", "深度学习", null, "ACTIVE", null,
                OffsetDateTime.now(), OffsetDateTime.now(), 0, 0, 0, List.of(), List.of());
        when(service.createCourse(any(), any())).thenReturn(item);

        mockMvc.perform(post("/api/admin/courses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"AI101\",\"name\":\"深度学习\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("AI101"));
    }

    @Test
    void listStudentCourses_returnsAuthorizedCourses() throws Exception {
        when(service.listStudentCourses(studentId)).thenReturn(List.of());

        mockMvc.perform(get("/api/admin/students/{studentId}/courses", studentId))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    @Test
    void teacherUpdatingForeignCourse_returns403() throws Exception {
        when(service.updateTeacherCourse(eq(teacherId), eq(courseId), any()))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "教师只能管理本人课程。"));

        mockMvc.perform(put("/api/admin/teachers/{teacherId}/courses/{courseId}", teacherId, courseId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"深度学习\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("教师只能管理本人课程。"));
    }
}