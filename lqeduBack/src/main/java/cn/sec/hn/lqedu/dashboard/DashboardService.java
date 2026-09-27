package cn.sec.hn.lqedu.dashboard;

import cn.sec.hn.lqedu.academic.AcademicRepository;
import cn.sec.hn.lqedu.assignment.AssignmentRepository;
import cn.sec.hn.lqedu.audit.AuditLogRecord;
import cn.sec.hn.lqedu.audit.AuditLogRepository;
import cn.sec.hn.lqedu.course.CourseRecord;
import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.AuthRole;
import cn.sec.hn.lqedu.iam.IamRepository;
import cn.sec.hn.lqedu.infrastructure.middleware.MiddlewareComponentHealth;
import cn.sec.hn.lqedu.infrastructure.middleware.MiddlewareHealthResponse;
import cn.sec.hn.lqedu.infrastructure.middleware.MiddlewareHealthService;
import cn.sec.hn.lqedu.lab.LabRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 看板类聚合服务。
 *
 * <p>本服务只做「读 + 拼装」，不写入任何表，因此第 1 期无需 Flyway 迁移。
 * 所有数字均来自现有表的真实查询；无法真实取得的能力统一通过
 * {@code notIntegrated} 显式暴露，由前端渲染「未接入」标注，
 * 禁止用假数据填充（方案文档 §六.7）。
 */
@Service
public class DashboardService {

    /** 看板「最近操作」面板展示条数。 */
    private static final int RECENT_AUDIT_LIMIT = 5;

    private final IamRepository iamRepository;
    private final CourseRepository courseRepository;
    private final LabRepository labRepository;
    private final AssignmentRepository assignmentRepository;
    private final AcademicRepository academicRepository;
    private final AuditLogRepository auditLogRepository;
    private final MiddlewareHealthService middlewareHealthService;

    public DashboardService(IamRepository iamRepository,
                            CourseRepository courseRepository,
                            LabRepository labRepository,
                            AssignmentRepository assignmentRepository,
                            AcademicRepository academicRepository,
                            AuditLogRepository auditLogRepository,
                            MiddlewareHealthService middlewareHealthService) {
        this.iamRepository = iamRepository;
        this.courseRepository = courseRepository;
        this.labRepository = labRepository;
        this.assignmentRepository = assignmentRepository;
        this.academicRepository = academicRepository;
        this.auditLogRepository = auditLogRepository;
        this.middlewareHealthService = middlewareHealthService;
    }

    /* ── 管理端数据看板 ── */

    public AdminDashboardSummaryResponse adminSummary() {
        long userCount = iamRepository.countUsers(null, null, null, null, null, null, null);
        long courseCount = courseRepository.countCourses(null, null);
        long templateCount = labRepository.countTemplates(null, null);
        long assignmentCount = assignmentRepository.countAssignments(null, null);
        long auditEventsLast24h = auditLogRepository.countSince(OffsetDateTime.now().minusHours(24));

        MiddlewareHealthResponse health = middlewareHealthService.checkAll();
        List<AdminDashboardSummaryResponse.Component> components = health.components().stream()
                .map(c -> new AdminDashboardSummaryResponse.Component(c.name(), c.status(), c.latencyMs()))
                .toList();
        long upCount = components.stream()
                .filter(c -> MiddlewareComponentHealth.STATUS_UP.equals(c.status()))
                .count();
        AdminDashboardSummaryResponse.MiddlewareSummary middleware =
                new AdminDashboardSummaryResponse.MiddlewareSummary(
                        health.status(),
                        health.checkedAt(),
                        components.size(),
                        upCount,
                        components.size() - upCount,
                        components);

        List<AdminDashboardSummaryResponse.RecentAuditEvent> recentEvents =
                auditLogRepository.list(null, null, null, RECENT_AUDIT_LIMIT, 0).stream()
                        .map(this::toRecentEvent)
                        .toList();

        return new AdminDashboardSummaryResponse(
                userCount,
                courseCount,
                templateCount,
                assignmentCount,
                auditEventsLast24h,
                Instant.now(),
                middleware,
                recentEvents,
                List.of(
                        "资源用量（CPU / 内存 / GPU / 存储）：未接入监控数据源（Prometheus 类），第 7 期接入",
                        "告警聚合：未接入（需 sys_alert 表与监控源写入），第 5 期落地"
                ));
    }

    private AdminDashboardSummaryResponse.RecentAuditEvent toRecentEvent(AuditLogRecord record) {
        return new AdminDashboardSummaryResponse.RecentAuditEvent(
                record.action(),
                record.actorDisplayName(),
                record.target(),
                record.success(),
                record.createdAt());
    }

    /* ── 教师教学工作台 ── */

    public TeacherDashboardSummaryResponse teacherSummary(UUID teacherId) {
        requireTeacher(teacherId);

        List<CourseRecord> courses = courseRepository.listCoursesByTeacher(teacherId);
        long assignmentCount = assignmentRepository.countAssignmentsForTeacher(teacherId, null, null);
        long publishedCount =
                assignmentRepository.countAssignmentsForTeacher(teacherId, null, "PUBLISHED");

        List<TeacherDashboardSummaryResponse.CourseBrief> courseBriefs = courses.stream()
                .map(c -> new TeacherDashboardSummaryResponse.CourseBrief(
                        c.id(), c.code(), c.name(), c.status(), c.studentCount()))
                .toList();

        return new TeacherDashboardSummaryResponse(
                teacherId,
                courseBriefs.size(),
                (long) courseBriefs.stream()
                        .filter(c -> "ACTIVE".equals(c.status()))
                        .count(),
                assignmentCount,
                publishedCount,
                academicRepository.countStudentsByTeacher(teacherId),
                assignmentRepository.countUngradedForTeacher(teacherId),
                courseBriefs,
                List.of(
                        "学情预警（缺交 / 低活跃学生）：依赖逐作业 analytics 与 missing-students 聚合，未接入",
                        "AI 调用量趋势与活跃度曲线：依赖调用日志按日聚合，第 8 期收尾"
                ));
    }

    /**
     * 归属校验：目标用户必须存在且确实持有教师角色。
     *
     * <p>避免把任意 userId 传进来就能读到一份「教师工作台」，
     * 也避免学生 / 管理员的 id 被误当成教师维度使用。
     */
    private void requireTeacher(UUID teacherId) {
        if (teacherId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少教师 ID。");
        }
        iamRepository.findUserById(teacherId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
        if (!iamRepository.findRoles(teacherId).contains(AuthRole.teacher)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "该用户不是教师，无法查看教学工作台。");
        }
    }
}
