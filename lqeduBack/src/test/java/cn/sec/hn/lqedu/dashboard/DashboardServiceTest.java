package cn.sec.hn.lqedu.dashboard;

import cn.sec.hn.lqedu.academic.AcademicRepository;
import cn.sec.hn.lqedu.assignment.AssignmentRepository;
import cn.sec.hn.lqedu.audit.AuditEventType;
import cn.sec.hn.lqedu.audit.AuditLogRecord;
import cn.sec.hn.lqedu.audit.AuditLogRepository;
import cn.sec.hn.lqedu.course.CourseRecord;
import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.AuthRole;
import cn.sec.hn.lqedu.iam.IamRepository;
import cn.sec.hn.lqedu.iam.UserRecord;
import cn.sec.hn.lqedu.infrastructure.middleware.MiddlewareComponentHealth;
import cn.sec.hn.lqedu.infrastructure.middleware.MiddlewareHealthResponse;
import cn.sec.hn.lqedu.infrastructure.middleware.MiddlewareHealthService;
import cn.sec.hn.lqedu.lab.LabRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

/**
 * {@link DashboardService} 单元测试。
 *
 * <p>重点覆盖三件事：真实计数是否被正确聚合、无法真实取得的能力是否
 * 如实出现在 {@code notIntegrated}（而非被假数据填充）、以及教师归属校验。
 */
@ExtendWith(MockitoExtension.class)
class DashboardServiceTest {

    @Mock
    private IamRepository iamRepository;

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private LabRepository labRepository;

    @Mock
    private AssignmentRepository assignmentRepository;

    @Mock
    private AcademicRepository academicRepository;

    @Mock
    private AuditLogRepository auditLogRepository;

    @Mock
    private MiddlewareHealthService middlewareHealthService;

    @InjectMocks
    private DashboardService service;

    private final UUID teacherId = UUID.randomUUID();
    private final UUID courseId = UUID.randomUUID();

    private UserRecord user() {
        return new UserRecord(teacherId, "teacher01", null, null, null, null,
                "张老师", null, null, null, null, null, "ACTIVE");
    }

    private CourseRecord course() {
        return new CourseRecord(courseId, null, "AI101", "深度学习基础", null, "ACTIVE", null,
                OffsetDateTime.now(), OffsetDateTime.now(), 1L, 2L, 30L);
    }

    private AuditLogRecord auditRecord() {
        return new AuditLogRecord(UUID.randomUUID(), AuditEventType.OPERATION, teacherId, "teacher",
                "teacher01", "张老师", "更新课程", "courses", "PUT", "/api/admin/courses/1", 200, true,
                "10.0.0.1", "JUnit", null, OffsetDateTime.now());
    }

    /* ── 管理端数据看板 ── */

    @Test
    void adminSummary_aggregatesRealCounts() {
        when(iamRepository.countUsers(isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull()))
                .thenReturn(2847L);
        when(courseRepository.countCourses(isNull(), isNull())).thenReturn(156L);
        when(labRepository.countTemplates(isNull(), isNull())).thenReturn(432L);
        when(assignmentRepository.countAssignments(isNull(), isNull())).thenReturn(89L);
        when(auditLogRepository.countSince(any(OffsetDateTime.class))).thenReturn(12L);
        when(middlewareHealthService.checkAll()).thenReturn(MiddlewareHealthResponse.of(List.of(
                MiddlewareComponentHealth.up("PostgreSQL", 3L),
                MiddlewareComponentHealth.up("Redis", 1L),
                MiddlewareComponentHealth.down("RabbitMQ", 0L))));
        when(auditLogRepository.list(isNull(), isNull(), isNull(), eq(5), eq(0)))
                .thenReturn(List.of(auditRecord()));

        AdminDashboardSummaryResponse summary = service.adminSummary();

        assertThat(summary.userCount()).isEqualTo(2847L);
        assertThat(summary.courseCount()).isEqualTo(156L);
        assertThat(summary.experimentTemplateCount()).isEqualTo(432L);
        assertThat(summary.assignmentCount()).isEqualTo(89L);
        assertThat(summary.auditEventsLast24h()).isEqualTo(12L);
        assertThat(summary.generatedAt()).isNotNull();

        // 中间件健康：3 个组件，1 个 DOWN → 整体 DOWN
        assertThat(summary.middleware().total()).isEqualTo(3L);
        assertThat(summary.middleware().up()).isEqualTo(2L);
        assertThat(summary.middleware().down()).isEqualTo(1L);
        assertThat(summary.middleware().status()).isEqualTo("DOWN");
        assertThat(summary.middleware().components()).hasSize(3);

        // 最近操作来自真实审计表
        assertThat(summary.recentAuditEvents()).hasSize(1);
        assertThat(summary.recentAuditEvents().get(0).action()).isEqualTo("更新课程");
        assertThat(summary.recentAuditEvents().get(0).actor()).isEqualTo("张老师");
    }

    @Test
    void adminSummary_marksNotIntegratedCapabilities() {
        when(iamRepository.countUsers(isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull()))
                .thenReturn(0L);
        when(courseRepository.countCourses(isNull(), isNull())).thenReturn(0L);
        when(labRepository.countTemplates(isNull(), isNull())).thenReturn(0L);
        when(assignmentRepository.countAssignments(isNull(), isNull())).thenReturn(0L);
        when(auditLogRepository.countSince(any(OffsetDateTime.class))).thenReturn(0L);
        when(middlewareHealthService.checkAll())
                .thenReturn(MiddlewareHealthResponse.of(List.of()));
        when(auditLogRepository.list(isNull(), isNull(), isNull(), eq(5), eq(0))).thenReturn(List.of());

        AdminDashboardSummaryResponse summary = service.adminSummary();

        // 资源用量与告警未接入，必须显式声明，不得返回假数字
        assertThat(summary.notIntegrated()).hasSize(2);
        assertThat(summary.notIntegrated().toString()).contains("未接入");
        assertThat(summary.notIntegrated().toString()).contains("资源用量");
        assertThat(summary.notIntegrated().toString()).contains("告警聚合");
    }

    /* ── 教师教学工作台 ── */

    @Test
    void teacherSummary_unknownUser_throwsNotFound() {
        when(iamRepository.findUserById(teacherId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.teacherSummary(teacherId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void teacherSummary_nonTeacherUser_throwsNotFound() {
        when(iamRepository.findUserById(teacherId)).thenReturn(Optional.of(user()));
        when(iamRepository.findRoles(teacherId)).thenReturn(List.of(AuthRole.student));

        assertThatThrownBy(() -> service.teacherSummary(teacherId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void teacherSummary_nullTeacherId_throwsBadRequest() {
        assertThatThrownBy(() -> service.teacherSummary(null))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void teacherSummary_aggregatesCoursesAssignmentsAndGrading() {
        when(iamRepository.findUserById(teacherId)).thenReturn(Optional.of(user()));
        when(iamRepository.findRoles(teacherId)).thenReturn(List.of(AuthRole.teacher));
        when(courseRepository.listCoursesByTeacher(teacherId)).thenReturn(List.of(course()));
        when(assignmentRepository.countAssignmentsForTeacher(eq(teacherId), isNull(), isNull()))
                .thenReturn(10L);
        when(assignmentRepository.countAssignmentsForTeacher(eq(teacherId), isNull(), eq("PUBLISHED")))
                .thenReturn(6L);
        when(academicRepository.countStudentsByTeacher(teacherId)).thenReturn(386L);
        when(assignmentRepository.countUngradedForTeacher(teacherId)).thenReturn(143L);

        TeacherDashboardSummaryResponse summary = service.teacherSummary(teacherId);

        assertThat(summary.teacherId()).isEqualTo(teacherId);
        assertThat(summary.courseCount()).isEqualTo(1L);
        assertThat(summary.activeCourseCount()).isEqualTo(1L);
        assertThat(summary.assignmentCount()).isEqualTo(10L);
        assertThat(summary.publishedAssignmentCount()).isEqualTo(6L);
        assertThat(summary.studentCount()).isEqualTo(386L);
        assertThat(summary.pendingGradingCount()).isEqualTo(143L);

        assertThat(summary.courses()).hasSize(1);
        assertThat(summary.courses().get(0).code()).isEqualTo("AI101");
        assertThat(summary.courses().get(0).studentCount()).isEqualTo(30L);

        // 学情预警与趋势曲线未接入，必须显式声明
        assertThat(summary.notIntegrated()).hasSize(2);
        assertThat(summary.notIntegrated().toString()).contains("未接入");
    }
}
