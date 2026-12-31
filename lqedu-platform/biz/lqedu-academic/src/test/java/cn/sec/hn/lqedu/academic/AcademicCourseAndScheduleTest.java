package cn.sec.hn.lqedu.academic;

import cn.sec.hn.lqedu.common.error.ApiExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AcademicCourseAndScheduleTest {

    private static final Pattern ID_PATTERN = Pattern.compile("\"id\":\"([0-9a-f\\-]+)\"");

    private JdbcTemplate jdbc;
    private MockMvc mockMvc;
    private UUID classId;
    private UUID teacherId;
    private UUID studentId;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:academic_course_" + UUID.randomUUID() + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                "sa",
                ""
        );
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("""
                CREATE TABLE edu_class (
                    id UUID PRIMARY KEY,
                    code VARCHAR(100),
                    name VARCHAR(160) NOT NULL,
                    join_code VARCHAR(100),
                    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE'
                )
                """);
        jdbc.execute("""
                CREATE TABLE edu_class_student (
                    class_id UUID NOT NULL,
                    student_id UUID NOT NULL,
                    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
                    source VARCHAR(40) NOT NULL DEFAULT 'JOIN_CODE_DIRECT',
                    requested_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    PRIMARY KEY (class_id, student_id)
                )
                """);
        jdbc.execute("""
                CREATE TABLE edu_course (
                    id UUID PRIMARY KEY,
                    code VARCHAR(80) NOT NULL UNIQUE,
                    title VARCHAR(200) NOT NULL,
                    semester VARCHAR(64) NOT NULL DEFAULT '2026-Autumn',
                    credits NUMERIC(4, 1) NOT NULL DEFAULT 3.0,
                    hours INTEGER NOT NULL DEFAULT 48,
                    description TEXT,
                    teacher_id UUID,
                    status VARCHAR(32) NOT NULL DEFAULT 'PUBLISHED',
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);
        jdbc.execute("""
                CREATE TABLE edu_course_class (
                    course_id UUID NOT NULL,
                    class_id UUID NOT NULL,
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    PRIMARY KEY (course_id, class_id)
                )
                """);
        jdbc.execute("""
                CREATE TABLE edu_course_chapter (
                    id UUID PRIMARY KEY,
                    course_id UUID NOT NULL,
                    sort_order INTEGER NOT NULL DEFAULT 1,
                    title VARCHAR(200) NOT NULL,
                    summary TEXT,
                    lab_template_id VARCHAR(120),
                    resource_url TEXT,
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);
        jdbc.execute("""
                CREATE TABLE edu_course_schedule (
                    id UUID PRIMARY KEY,
                    course_id UUID NOT NULL,
                    class_id UUID,
                    teacher_id UUID,
                    weekday INTEGER NOT NULL,
                    slot_index INTEGER NOT NULL,
                    start_week INTEGER NOT NULL DEFAULT 1,
                    end_week INTEGER NOT NULL DEFAULT 16,
                    room VARCHAR(120) NOT NULL,
                    semester VARCHAR(64) NOT NULL DEFAULT '2026-Autumn',
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);

        classId = UUID.randomUUID();
        teacherId = UUID.randomUUID();
        studentId = UUID.randomUUID();
        jdbc.update("INSERT INTO edu_class (id, code, name, join_code, status) VALUES (?, 'AI-2026-1', '人工智能 2026 级 1 班', 'JOIN2026', 'ACTIVE')", classId);
        jdbc.update("INSERT INTO edu_class_student (class_id, student_id, status, source) VALUES (?, ?, 'ACTIVE', 'JOIN_CODE_DIRECT')", classId, studentId);

        AcademicCourseRepository repo = new AcademicCourseRepository(jdbc);
        AcademicCourseService service = new AcademicCourseService(repo);
        mockMvc = MockMvcBuilders.standaloneSetup(new AcademicCourseController(service))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("教务课程、章节大纲、排课冲突检测与学生课表全流程闭环")
    void fullCourseChapterAndScheduleLifecycle() throws Exception {
        MvcResult createCourseRes = mockMvc.perform(post("/api/admin/academic/courses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "AI-301",
                                  "title": "深度学习原理与大模型工程",
                                  "semester": "2026-Autumn",
                                  "credits": 4.0,
                                  "hours": 64,
                                  "description": "含 PyTorch 与分布式推理实训",
                                  "teacherId": "%s",
                                  "classIds": ["%s"]
                                }
                                """.formatted(teacherId, classId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("AI-301"))
                .andExpect(jsonPath("$.classCount").value(1))
                .andReturn();

        String courseId = extractFirstId(createCourseRes.getResponse().getContentAsString());

        // 添加章节并关联实训模板
        MvcResult chapterRes = mockMvc.perform(post("/api/admin/academic/courses/{courseId}/chapters", courseId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sortOrder": 1,
                                  "title": "第 1 章 Transformer 注意力机制",
                                  "summary": "手写 Multi-Head Attention 与位置编码",
                                  "labTemplateId": "tpl-transformer-01"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("第 1 章 Transformer 注意力机制"))
                .andReturn();
        String chapterId = extractFirstId(chapterRes.getResponse().getContentAsString());

        // 更新章节
        mockMvc.perform(put("/api/admin/academic/courses/{courseId}/chapters/{chapterId}", courseId, chapterId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sortOrder": 1,
                                  "title": "第 1 章 Transformer 与 KV Cache",
                                  "labTemplateId": "tpl-transformer-01"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("第 1 章 Transformer 与 KV Cache"));

        // 排课：周一第 1 大节（slotIndex=0），第 1-16 周，A301 实验室
        MvcResult schedRes = mockMvc.perform(post("/api/admin/academic/schedules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "courseId": "%s",
                                  "classId": "%s",
                                  "weekday": 1,
                                  "slotIndex": 0,
                                  "startWeek": 1,
                                  "endWeek": 16,
                                  "room": "AI-Lab-A301"
                                }
                                """.formatted(courseId, classId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courseCode").value("AI-301"))
                .andExpect(jsonPath("$.className").value("人工智能 2026 级 1 班"))
                .andExpect(jsonPath("$.room").value("AI-Lab-A301"))
                .andReturn();
        String scheduleId = extractFirstId(schedRes.getResponse().getContentAsString());

        // 同班级同节次重叠周次应报 409 冲突
        mockMvc.perform(post("/api/admin/academic/schedules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "courseId": "%s",
                                  "classId": "%s",
                                  "weekday": 1,
                                  "slotIndex": 0,
                                  "startWeek": 8,
                                  "endWeek": 12,
                                  "room": "AI-Lab-B202"
                                }
                                """.formatted(courseId, classId)))
                .andExpect(status().isConflict());

        // 按学生维度查询真实课表与在读班级
        mockMvc.perform(get("/api/admin/academic/schedules").param("studentId", studentId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].courseTitle").value("深度学习原理与大模型工程"))
                .andExpect(jsonPath("$[0].room").value("AI-Lab-A301"));

        mockMvc.perform(get("/api/admin/academic/students/{studentId}/classes", studentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].classCode").value("AI-2026-1"))
                .andExpect(jsonPath("$[0].membershipStatus").value("ACTIVE"));

        // 课程详情含章节与排课
        mockMvc.perform(get("/api/admin/academic/courses/{id}", courseId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.course.chapterCount").value(1))
                .andExpect(jsonPath("$.chapters.length()").value(1))
                .andExpect(jsonPath("$.schedules.length()").value(1));

        // 清理排课与课程
        mockMvc.perform(delete("/api/admin/academic/schedules/{id}", scheduleId))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/admin/academic/courses/{id}", courseId))
                .andExpect(status().isNoContent());
    }

    private String extractFirstId(String json) {
        Matcher matcher = ID_PATTERN.matcher(json);
        if (!matcher.find()) {
            throw new IllegalStateException("Missing id in response: " + json);
        }
        return matcher.group(1);
    }
}
