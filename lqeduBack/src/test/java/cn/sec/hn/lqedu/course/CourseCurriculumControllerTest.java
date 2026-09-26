package cn.sec.hn.lqedu.course;

import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.ApiExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CourseCurriculumControllerTest {

    private final CourseCurriculumService service = mock(CourseCurriculumService.class);
    private MockMvc mockMvc;

    private final UUID courseId = UUID.randomUUID();
    private final UUID chapterId = UUID.randomUUID();
    private final UUID teacherId = UUID.randomUUID();
    private final UUID studentId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new CourseCurriculumController(service))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void getChapterTree_returnsNestedChapters() throws Exception {
        CourseChapterResponse child = new CourseChapterResponse(
                chapterId, courseId, null, "1.1 节", null, 1, "ACTIVE", 0, List.of(), List.of());
        CourseChapterResponse root = new CourseChapterResponse(
                UUID.randomUUID(), courseId, null, "第 1 章", null, 1, "ACTIVE", 0, List.of(child), List.of());
        when(service.getChapterTree(courseId)).thenReturn(List.of(root));

        mockMvc.perform(get("/api/admin/courses/{courseId}/chapters", courseId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("第 1 章"))
                .andExpect(jsonPath("$[0].children[0].title").value("1.1 节"));
    }

    @Test
    void createChapter_returnsChapter() throws Exception {
        CourseChapterResponse created = new CourseChapterResponse(
                chapterId, courseId, null, "第 2 章", null, 2, "ACTIVE", 0, List.of(), List.of());
        when(service.createChapter(any(), any())).thenReturn(created);

        mockMvc.perform(post("/api/admin/courses/{courseId}/chapters", courseId)
                        .contentType("application/json")
                        .content("{\"title\":\"第 2 章\",\"sortOrder\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("第 2 章"));
    }

    @Test
    void listResources_returnsPage() throws Exception {
        when(service.listResources(chapterId, null, null, 1, 20))
                .thenReturn(new CourseResourcePageResponse(List.of(), 0, 1, 20));

        mockMvc.perform(get("/api/admin/chapters/{chapterId}/resources", chapterId))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"items\":[],\"total\":0,\"page\":1,\"pageSize\":20}"));
    }

    @Test
    void getStudentCurriculum_foreignCourse_returns403() throws Exception {
        when(service.getStudentCurriculum(studentId, courseId))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "该课程未对您开放。"));

        mockMvc.perform(get("/api/admin/students/{studentId}/courses/{courseId}/curriculum", studentId, courseId))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("该课程未对您开放。"));
    }

    @Test
    void teacherCreateChapter_foreignCourse_returns403() throws Exception {
        when(service.teacherCreateChapter(any(), any(), any()))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "教师只能管理本人课程。"));

        mockMvc.perform(post("/api/admin/teachers/{teacherId}/courses/{courseId}/chapters", teacherId, courseId)
                        .contentType("application/json")
                        .content("{\"title\":\"新章节\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("教师只能管理本人课程。"));
    }

    private static <T> T any() {
        return org.mockito.ArgumentMatchers.any();
    }
}