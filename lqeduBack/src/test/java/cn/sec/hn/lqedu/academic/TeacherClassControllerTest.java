package cn.sec.hn.lqedu.academic;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TeacherClassControllerTest {

    private final AcademicService service = mock(AcademicService.class);
    private MockMvc mockMvc;

    private final UUID teacherId = UUID.randomUUID();
    private final UUID classId = UUID.randomUUID();
    private final UUID studentId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new TeacherClassController(service))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void listStudents_returnsPageWithStats() throws Exception {
        ClassStudentStats stats = new ClassStudentStats(2, 1, 2, 0, 1);
        when(service.listTeacherClassStudents(teacherId, classId, null, null, 1, 20))
                .thenReturn(new ClassStudentPageResponse(List.of(), 0, 1, 20, stats));

        mockMvc.perform(get("/api/admin/teachers/{teacherId}/classes/{classId}/students",
                        teacherId, classId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.memberCount").value(2))
                .andExpect(jsonPath("$.stats.pendingCount").value(1))
                .andExpect(jsonPath("$.stats.neverLoggedIn").value(1));
    }

    @Test
    void getClass_returnsClass() throws Exception {
        ClassResponse response = new ClassResponse(classId, null, null, null, "AI2101", "AI2101班",
                "TEACHING", 2026, "JOIN123", true, "TEACHER_APPROVAL", "ACTIVE", 10, 1, 1);
        when(service.getTeacherClass(teacherId, classId)).thenReturn(response);

        mockMvc.perform(get("/api/admin/teachers/{teacherId}/classes/{classId}", teacherId, classId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("AI2101班"));
    }

    @Test
    void removeStudent_returnsUpdatedClass() throws Exception {
        ClassResponse response = new ClassResponse(classId, null, null, null, "AI2101", "AI2101班",
                "TEACHING", 2026, "JOIN123", true, "TEACHER_APPROVAL", "ACTIVE", 9, 0, 1);
        when(service.removeStudentFromTeacherClass(teacherId, classId, studentId)).thenReturn(response);

        mockMvc.perform(delete("/api/admin/teachers/{teacherId}/classes/{classId}/students/{studentId}",
                        teacherId, classId, studentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.studentCount").value(9));
    }

    @Test
    void inviteStudents_foreignClass_returns403() throws Exception {
        when(service.inviteStudentsToTeacherClass(
                teacherId, classId, new ClassMembersUpdateRequest(List.of(), null)))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "教师只能访问自己负责的班级。"));

        mockMvc.perform(post("/api/admin/teachers/{teacherId}/classes/{classId}/students",
                        teacherId, classId)
                        .contentType("application/json")
                        .content("{\"userIds\":[]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("教师只能访问自己负责的班级。"));
    }
}