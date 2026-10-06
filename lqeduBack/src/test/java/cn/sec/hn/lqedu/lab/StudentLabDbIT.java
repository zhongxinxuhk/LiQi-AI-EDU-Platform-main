package cn.sec.hn.lqedu.lab;

import cn.sec.hn.lqedu.course.CourseCurriculumRepository;
import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.IamRepository;
import cn.sec.hn.lqedu.workspace.WorkspaceRepository;
import cn.sec.hn.lqedu.workspace.WorkspaceService;
import cn.sec.hn.lqedu.workspace.WorkspaceSessionRecord;
import cn.sec.hn.lqedu.workspace.WorkspaceSessionResponse;
import cn.sec.hn.lqedu.workspace.WorkspaceStartRequest;
import cn.sec.hn.lqedu.workspace.WorkspaceStopRequest;
import cn.sec.hn.lqedu.workspace.WorkspaceStopResponse;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 学生实验目录与工作区生命周期的真实数据库集成测试（第 6 期）。
 *
 * <p>为什么需要它：第 6 期新增的学生目录 SQL（发布态 ∩ 本人选课 ∩ 类型/关键词过滤）
 * 与工作区停止 SQL 都是手写 {@code JdbcTemplate} 语句 —— 单元测试把 Repository 全 mock 掉，
 * 验证不到「SQL 能不能跑、可见性口径对不对」。这里用免 Docker 的嵌入式 PG 16.9
 * 真实跑 {@code V1..V15} 迁移，再用手工装配的真实 Repository / Service 断言。
 *
 * <p>不违反「建表可做，但不灌数据」：所有夹具由本类在测试期用 JDBC 直接写入，
 * 不进任何迁移脚本，也不写入任何被应用使用的库。
 */
class StudentLabDbIT {

    private static EmbeddedPostgres postgres;
    private static JdbcTemplate jdbc;
    private static LabService labService;
    private static WorkspaceService workspaceService;
    private static WorkspaceRepository workspaceRepository;

    private static int templatesAtMigration;
    private static int workspaceSessionsAtMigration;

    private static final UUID studentId = UUID.randomUUID();
    private static final UUID pendingStudentId = UUID.randomUUID();
    private static final UUID courseA = UUID.randomUUID();
    private static final UUID courseB = UUID.randomUUID();
    private static final UUID classA = UUID.randomUUID();
    private static final UUID classPending = UUID.randomUUID();
    private static final UUID imageId = UUID.randomUUID();
    private static final UUID datasetId = UUID.randomUUID();
    private static final UUID codingLab = UUID.randomUUID();
    private static final UUID trainingLab = UUID.randomUUID();
    private static final UUID draftLab = UUID.randomUUID();
    private static final UUID foreignLab = UUID.randomUUID();

    @BeforeAll
    static void startDatabaseAndRunMigrations() throws Exception {
        // locale 必须钉成 C：与容器生产一致，避免中文 ORDER BY 随宿主机排序规则漂移。
        postgres = EmbeddedPostgres.builder()
                .setPort(0)
                .setLocaleConfig("locale", "C")
                .start();

        DataSource dataSource = postgres.getPostgresDatabase();
        jdbc = new JdbcTemplate(dataSource);

        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .load()
                .migrate();

        // 必须在写入任何夹具之前采样：迁移不得自带本域的演示数据
        templatesAtMigration = countOf("edu_experiment_template");
        workspaceSessionsAtMigration = countOf("lab_workspace_session");

        labService = new LabService(
                new LabRepository(jdbc),
                new CourseRepository(jdbc),
                new CourseCurriculumRepository(jdbc));
        workspaceRepository = new WorkspaceRepository(jdbc);
        workspaceService = new WorkspaceService(
                workspaceRepository, new IamRepository(jdbc), Duration.ofHours(4), "stub");

        seedFixtures();
    }

    @AfterAll
    static void stopDatabase() throws Exception {
        if (postgres != null) {
            postgres.close();
        }
    }

    /* ══════════════════════════════════════════════════════════════════
       一、迁移与种子口径
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void migrationsCarryNoDemoDataForLabs() {
        assertThat(templatesAtMigration).isZero();
        assertThat(workspaceSessionsAtMigration).isZero();
    }

    /* ══════════════════════════════════════════════════════════════════
       二、学生实验目录（可见性 / 过滤 / 搜索）
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void directoryOnlyReturnsPublishedLabsOfEnrolledCourses() {
        List<StudentLabSummaryResponse> items = labService.listStudentLabs(studentId, null, null);

        assertThat(items).extracting(StudentLabSummaryResponse::id)
                .containsExactlyInAnyOrder(codingLab, trainingLab)
                .doesNotContain(draftLab, foreignLab);

        StudentLabSummaryResponse training = items.stream()
                .filter(item -> item.id().equals(trainingLab)).findFirst().orElseThrow();
        assertThat(training.courseName()).isEqualTo("深度学习");
        assertThat(training.imageName()).isEqualTo("python-ml");
        assertThat(training.datasetName()).isEqualTo("energy.csv");
        assertThat(training.cpuMilli()).isEqualTo(4000);
        assertThat(training.memoryMb()).isEqualTo(8192);
        assertThat(training.gpu()).isEqualTo(1);
    }

    @Test
    void directorySupportsTypeFilterAndKeywordSearch() {
        assertThat(labService.listStudentLabs(studentId, "coding", null))
                .extracting(StudentLabSummaryResponse::id).containsExactly(codingLab);
        assertThat(labService.listStudentLabs(studentId, "TRAINING", null))
                .extracting(StudentLabSummaryResponse::id).containsExactly(trainingLab);

        // 关键词分别命中：标题 / 课程名 / 实验说明
        assertThat(labService.listStudentLabs(studentId, null, "图像"))
                .extracting(StudentLabSummaryResponse::id).containsExactly(trainingLab);
        assertThat(labService.listStudentLabs(studentId, null, "深度"))
                .extracting(StudentLabSummaryResponse::id).containsExactlyInAnyOrder(codingLab, trainingLab);
        assertThat(labService.listStudentLabs(studentId, null, "梯度"))
                .extracting(StudentLabSummaryResponse::id).containsExactly(codingLab);
        assertThat(labService.listStudentLabs(studentId, null, "不存在的关键词")).isEmpty();
    }

    @Test
    void directoryRejectsUnknownType() {
        assertThatThrownBy(() -> labService.listStudentLabs(studentId, "HACK", null))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void directoryIgnoresPendingEnrollment() {
        // 该生处于 INVITED_PENDING_STUDENT（未被接受），即使班级已绑定课程也不可见
        assertThat(labService.listStudentLabs(pendingStudentId, null, null)).isEmpty();
    }

    @Test
    void directoryOrdersByUpdatedAtDesc() {
        jdbc.update("UPDATE edu_experiment_template SET updated_at = TIMESTAMPTZ '2026-01-01 00:00:00+08' WHERE id = ?", codingLab);
        jdbc.update("UPDATE edu_experiment_template SET updated_at = TIMESTAMPTZ '2026-02-01 00:00:00+08' WHERE id = ?", trainingLab);

        assertThat(labService.listStudentLabs(studentId, null, null))
                .extracting(StudentLabSummaryResponse::id)
                .containsExactly(trainingLab, codingLab);
    }

    /* ══════════════════════════════════════════════════════════════════
       三、学生实验详情
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void detailReturnsNotIntegratedDeclaration() {
        StudentLabDetailResponse detail = labService.getStudentLab(studentId, codingLab);

        assertThat(detail.title()).isEqualTo("线性回归实验");
        assertThat(detail.courseName()).isEqualTo("深度学习");
        assertThat(detail.instructions()).isEqualTo("梯度下降实验");
        assertThat(detail.notIntegrated()).hasSize(3);
    }

    @Test
    void detailHidesDraftAndForeignCourseLabs() {
        assertThatThrownBy(() -> labService.getStudentLab(studentId, draftLab))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThatThrownBy(() -> labService.getStudentLab(studentId, foreignLab))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    /* ══════════════════════════════════════════════════════════════════
       四、工作区生命周期与归属校验
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void workspaceStartStopLifecycleOnRealSql() {
        WorkspaceSessionResponse started = workspaceService.startWorkspace(
                new WorkspaceStartRequest(studentId, codingLab.toString(), "jupyter"));
        assertThat(started.status()).isEqualTo("RUNNING");

        WorkspaceSessionRecord record = workspaceRepository.findActiveSession(started.sessionId()).orElseThrow();
        assertThat(record.userId()).isEqualTo(studentId);

        // 他人不能停止（且不会改变状态）
        assertThatThrownBy(() -> workspaceService.stopWorkspace(
                started.sessionId(), new WorkspaceStopRequest(UUID.randomUUID())))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(workspaceRepository.findById(started.sessionId()).orElseThrow().status())
                .isEqualTo("RUNNING");

        WorkspaceStopResponse stopped = workspaceService.stopWorkspace(
                started.sessionId(), new WorkspaceStopRequest(studentId));
        assertThat(stopped.status()).isEqualTo("STOPPED");
        assertThat(workspaceRepository.findActiveSession(started.sessionId())).isEmpty();
        assertThat(workspaceRepository.findById(started.sessionId())).isPresent();

        // 幂等：重复停止不报错
        assertThat(workspaceService.stopWorkspace(
                started.sessionId(), new WorkspaceStopRequest(studentId)).status()).isEqualTo("STOPPED");
    }

    @Test
    void workspaceRestartAfterStopReturnsRunningSession() {
        WorkspaceSessionResponse first = workspaceService.startWorkspace(
                new WorkspaceStartRequest(studentId, trainingLab.toString(), "jupyter"));
        workspaceService.stopWorkspace(first.sessionId(), new WorkspaceStopRequest(studentId));

        WorkspaceSessionResponse second = workspaceService.startWorkspace(
                new WorkspaceStartRequest(studentId, trainingLab.toString(), "jupyter"));

        assertThat(second.status()).isEqualTo("RUNNING");
        assertThat(workspaceRepository.findActiveSession(second.sessionId())).isPresent();
    }

    @Test
    void workspaceProxyRejectsForeignOwner() {
        // 直接构造一个归属他人的活跃会话
        UUID otherUser = UUID.randomUUID();
        insertUser(otherUser, "stu-lab-other");
        WorkspaceSessionResponse session = workspaceService.startWorkspace(
                new WorkspaceStartRequest(otherUser, foreignLab.toString(), "jupyter"));

        assertThatThrownBy(() -> workspaceService.requireOwnedActiveSession(session.sessionId(), studentId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(workspaceService.requireOwnedActiveSession(session.sessionId(), otherUser))
                .extracting(WorkspaceSessionRecord::userId).isEqualTo(otherUser);
    }

    @Test
    void workspaceStartWithoutProvisionerFailsClosed() {
        WorkspaceService productionLike = new WorkspaceService(
                workspaceRepository, new IamRepository(jdbc), Duration.ofHours(4), "none");

        assertThat(productionLike.capability().available()).isFalse();
        assertThat(productionLike.capability().message()).contains("未部署");
        assertThatThrownBy(() -> productionLike.startWorkspace(
                new WorkspaceStartRequest(studentId, codingLab.toString(), "jupyter")))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    /* ── 夹具 ── */

    private static void seedFixtures() {
        insertUser(studentId, "stu-lab-1");
        insertUser(pendingStudentId, "stu-lab-pending");

        jdbc.update("INSERT INTO edu_course (id, name, status) VALUES (?, '深度学习', 'ACTIVE')", courseA);
        jdbc.update("INSERT INTO edu_course (id, name, status) VALUES (?, '数据挖掘', 'ACTIVE')", courseB);
        jdbc.update("INSERT INTO edu_class (id, name, status) VALUES (?, 'AI2101', 'ACTIVE')", classA);
        jdbc.update("INSERT INTO edu_class (id, name, status) VALUES (?, 'AI2102', 'ACTIVE')", classPending);

        jdbc.update("INSERT INTO edu_course_class (course_id, class_id, status) VALUES (?, ?, 'ACTIVE')", courseA, classA);
        jdbc.update("INSERT INTO edu_course_class (course_id, class_id, status) VALUES (?, ?, 'ACTIVE')", courseB, classPending);

        jdbc.update("INSERT INTO edu_class_student (class_id, student_id, status) VALUES (?, ?, 'ACTIVE')", classA, studentId);
        jdbc.update("INSERT INTO edu_class_student (class_id, student_id, status) VALUES (?, ?, 'INVITED_PENDING_STUDENT')",
                classPending, pendingStudentId);

        jdbc.update("INSERT INTO edu_lab_image (id, name, tag, framework, status) VALUES (?, 'python-ml', '3.11', 'pytorch', 'PUBLISHED')", imageId);
        jdbc.update("INSERT INTO edu_dataset (id, name, scope, course_id, status) VALUES (?, 'energy.csv', 'COURSE', ?, 'ACTIVE')",
                datasetId, courseA);

        insertTemplate(codingLab, courseA, "线性回归实验", "CODING", null, null, 1000, 2048, 0, "梯度下降实验", "PUBLISHED");
        insertTemplate(trainingLab, courseA, "CNN 图像分类", "TRAINING", imageId, datasetId, 4000, 8192, 1, "模型训练流程", "PUBLISHED");
        insertTemplate(draftLab, courseA, "未发布实验", "CODING", null, null, 1000, 2048, 0, null, "DRAFT");
        insertTemplate(foreignLab, courseB, "外部课程实验", "DATA", null, null, 1000, 2048, 0, null, "PUBLISHED");
    }

    private static void insertUser(UUID id, String username) {
        jdbc.update("INSERT INTO app_user (id, username, display_name_zh, status) VALUES (?, ?, '测试学生', 'ACTIVE')",
                id, username);
    }

    private static void insertTemplate(UUID id, UUID courseId, String title, String type,
                                       UUID imageId, UUID datasetId, int cpuMilli, int memoryMb,
                                       int gpu, String instructions, String status) {
        jdbc.update("""
                INSERT INTO edu_experiment_template (
                    id, course_id, title, type, image_id, dataset_id,
                    cpu_milli, memory_mb, gpu, instructions, status
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, courseId, title, type, imageId, datasetId, cpuMilli, memoryMb, gpu, instructions, status);
    }

    private static int countOf(String table) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        return count == null ? 0 : count;
    }
}
