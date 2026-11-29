package cn.sec.hn.lqedu.profile;

import cn.sec.hn.lqedu.analytics.AnalyticsRepository;
import cn.sec.hn.lqedu.analytics.GradebookRow;
import cn.sec.hn.lqedu.assignment.AssignmentRepository;
import cn.sec.hn.lqedu.assignment.AssignmentService;
import cn.sec.hn.lqedu.assignment.SubmissionUpsertRequest;
import cn.sec.hn.lqedu.course.CourseCurriculumRepository;
import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.AuthRole;
import cn.sec.hn.lqedu.iam.IamRepository;
import cn.sec.hn.lqedu.learning.LearningEventRecord;
import cn.sec.hn.lqedu.learning.LearningEventRepository;
import cn.sec.hn.lqedu.learning.LearningEventType;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 学生学业档案的真实数据库集成测试（第 3 期的收尾补测）。
 *
 * <p><b>为什么需要这个类</b>：第 3 期的成绩聚合 SQL、学习轨迹 SQL 与
 * {@code V15__learning_event.sql} 迁移，在交付时<b>从未在真实 PostgreSQL 上执行过一次</b>
 * —— 单元测试把 Repository 全部 mock 掉了，只验证了「调用方怎么拼装返回值」，
 * 验证不到「SQL 本身能不能跑、跑出来的数对不对」。这正是本类要堵的缺口。
 *
 * <p><b>为什么是 {@code *IT} 而不是 {@code *Test}</b>：本类要拉起一个真实的
 * PostgreSQL 子进程（首次约 10~15 秒，另需解压约 100MB 二进制）。放进日常
 * {@code mvn test} 会显著拖慢回归，故按 Maven 惯例交给 failsafe，用
 * <b>{@code mvn verify}</b> 执行；{@code mvn test} 的行为与耗时完全不变。
 *
 * <p><b>不依赖 Spring 容器</b>：只手动装配 Repository / Service + 真实
 * {@code JdbcTemplate}。这样本类既不启动无关中间件（Redis / RabbitMQ / gRPC），
 * 又能让「Service → Repository → 真实 SQL → 真实迁移」整条链路都是真的，
 * 只排除 Spring 的依赖注入本身。
 *
 * <p><b>不违反「建表可做，但不灌数据」的约定</b>：所有夹具都由本类在测试期
 * 直接用 JDBC 写入，不进任何迁移脚本，也不写入任何被应用使用的库。
 */
class StudentProfileDbIT {

    /** 迁移链上应有的版本数（V1..V29）。新增迁移时必须同步改这里，否则本测试会失败提醒。 */
    private static final int EXPECTED_MIGRATIONS = 29;

    private static EmbeddedPostgres postgres;
    private static DataSource dataSource;
    private static JdbcTemplate jdbc;
    private static TransactionTemplate tx;

    private static StudentProfileRepository profileRepository;
    private static LearningEventRepository learningEventRepository;
    private static CourseRepository courseRepository;
    private static IamRepository iamRepository;
    private static StudentProfileService service;

    /** 迁移刚跑完、本类尚未写入任何夹具时的行数快照，用于断言「迁移不灌演示数据」。 */
    private static SeedSnapshot seedAtMigration;

    private record SeedSnapshot(int users, int courses, int assignments, int submissions,
                               int learningEvents, int preferences, int scheduleSlots) {
    }

    @BeforeAll
    static void startDatabaseAndRunMigrations() throws Exception {
        // ⚠️ 两个必须显式设置的项，都是踩过才知道的：
        //  1. setLocaleConfig 的 key 是 **initdb 的长选项名**（内部拼成 --key=value），
        //     传 ("C","UTF-8") 会拼出非法的 --C=UTF-8 而直接启动失败。编码无需设置：
        //     Zonky 恒以 -E UTF-8 初始化，故 server_encoding 必为 UTF8。
        //  2. 不钉 locale 的话，数据库会继承宿主机的 Chinese (Simplified)_China.936
        //     排序规则，中文 ORDER BY 的次序随机器而变（生产是 alpine 容器）。
        //     这里钉成 C，与生产的 C 语义一致且可复现。
        postgres = EmbeddedPostgres.builder()
                .setPort(0)
                .setLocaleConfig("locale", "C")
                .start();

        dataSource = postgres.getPostgresDatabase();
        jdbc = new JdbcTemplate(dataSource);
        tx = new TransactionTemplate(new DataSourceTransactionManager(dataSource));

        // 真实跑一遍 V1..V29 —— 这一步本身就是被测对象
        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .load();
        flyway.migrate();

        // 手工装配：真实 Repository + 真实 Service，无一为 mock
        profileRepository = new StudentProfileRepository(jdbc);
        learningEventRepository = new LearningEventRepository(jdbc);
        courseRepository = new CourseRepository(jdbc);
        iamRepository = new IamRepository(jdbc);
        service = new StudentProfileService(profileRepository, learningEventRepository,
                courseRepository, iamRepository);

        // 必须在写入任何夹具之前采样，否则测不出「迁移自带演示数据」
        seedAtMigration = new SeedSnapshot(
                count("app_user"),
                count("edu_course"),
                count("edu_assignment"),
                count("edu_submission"),
                count("edu_learning_event"),
                count("app_user_preference"),
                count("edu_schedule_slot"));
    }

    @AfterAll
    static void stopDatabase() throws Exception {
        if (postgres != null) {
            postgres.close();
        }
    }

    @Test
    void gradedAssignmentRejectsResubmissionWithoutAddingLearningEvent() {
        UUID student = newStudent("it_assignment_resubmission");
        UUID course = newCourse("IT-RETRY", "重交测试课");
        UUID group = newClass("IT-RETRY", "重交测试班");
        linkCourseToClass(course, group);
        enroll(group, student);
        UUID assignment = newAssignment(course, "作业", "10");
        var assignments = new AssignmentService(new AssignmentRepository(jdbc), courseRepository,
                new CourseCurriculumRepository(jdbc), learningEventRepository);
        tx.executeWithoutResult(ignored -> assignments.studentSubmit(student, assignment,
                new SubmissionUpsertRequest("初稿", null)));
        var revised = tx.execute(ignored -> assignments.studentSubmit(student, assignment,
                new SubmissionUpsertRequest("定稿", "/work/final.pdf")));
        jdbc.update("UPDATE edu_submission SET score = 0, status = 'GRADED', feedback = '评语' WHERE id = ?",
                revised.id());
        var graded = assignments.studentGetSubmission(student, assignment);

        assertThatThrownBy(() -> tx.executeWithoutResult(ignored -> assignments.studentSubmit(student,
                assignment, new SubmissionUpsertRequest("被拒的修改", "/work/new.pdf"))))
                .isInstanceOfSatisfying(ApiException.class,
                        error -> assertThat(error.status()).isEqualTo(HttpStatus.CONFLICT));
        assertThat(assignments.studentGetSubmission(student, assignment)).isEqualTo(graded);
        assertThat(graded.content()).isEqualTo("定稿");
        assertThat(graded.score()).isEqualByComparingTo("0");
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM edu_learning_event WHERE user_id = ? AND event_type = 'ASSIGNMENT_SUBMITTED'",
                Integer.class, student)).isEqualTo(2);
    }

    /* ══════════════════════════════════════════════════════════════════
       一、迁移链与库环境
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void migrate_appliesWholeChainOnTargetMajorVersion() {
        Integer applied = jdbc.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success", Integer.class);
        Integer failed = jdbc.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE NOT success", Integer.class);

        assertThat(applied).as("V1..V29 应全部成功").isEqualTo(EXPECTED_MIGRATIONS);
        assertThat(failed).as("不应有失败的迁移").isZero();

        // 与 docker/docker-compose.yml 的 postgres:16.6-alpine 对齐；大版本漂移时这条会失败
        assertThat(jdbc.queryForObject("SHOW server_version_num", String.class))
                .as("集成测试必须跑在生产同一大版本上")
                .startsWith("16");
        assertThat(jdbc.queryForObject("SHOW server_encoding", String.class))
                .as("中文种子数据往返的前提")
                .isEqualTo("UTF8");
    }

    @Test
    void migrate_createsLearningEventSchemaWithExpectedShape() {
        List<String> columns = jdbc.queryForList("""
                SELECT column_name FROM information_schema.columns
                 WHERE table_name = 'edu_learning_event'
                 ORDER BY column_name
                """, String.class);
        assertThat(columns).containsExactly(
                "created_at", "event_type", "id", "object_id", "object_type", "user_id");

        List<String> indexes = jdbc.queryForList("""
                SELECT indexname FROM pg_indexes
                 WHERE tablename = 'edu_learning_event'
                 ORDER BY indexname
                """, String.class);
        assertThat(indexes).contains(
                "idx_edu_learning_event_user_time",
                "idx_edu_learning_event_type_time");

        // created_at NOT NULL 且默认 NOW()：默认值兜底，但写入方显式传 clock_timestamp()
        assertThat(jdbc.queryForObject("""
                SELECT is_nullable FROM information_schema.columns
                 WHERE table_name = 'edu_learning_event' AND column_name = 'created_at'
                """, String.class)).isEqualTo("NO");
        assertThat(jdbc.queryForObject("""
                SELECT column_default FROM information_schema.columns
                 WHERE table_name = 'edu_learning_event' AND column_name = 'created_at'
                """, String.class)).containsIgnoringCase("now()");

        // 外键只在 user_id（删除用户则清理其事件）；object_id 刻意无外键 —— 弱引用
        List<String> fkColumns = jdbc.queryForList("""
                SELECT kcu.column_name
                  FROM information_schema.table_constraints tc
                  JOIN information_schema.key_column_usage kcu
                    ON kcu.constraint_name = tc.constraint_name
                 WHERE tc.table_name = 'edu_learning_event'
                   AND tc.constraint_type = 'FOREIGN KEY'
                """, String.class);
        assertThat(fkColumns).containsExactly("user_id");

        String deleteRule = jdbc.queryForObject("""
                SELECT rc.delete_rule
                  FROM information_schema.referential_constraints rc
                  JOIN information_schema.table_constraints tc
                    ON tc.constraint_name = rc.constraint_name
                 WHERE tc.table_name = 'edu_learning_event'
                """, String.class);
        assertThat(deleteRule).isEqualTo("CASCADE");
    }

    @Test
    void migrate_insertsNoDemoDataIntoBusinessTables() {
        // 对应实施方案 §七.3「空数据有明确空态，不显示假数据」与「建表可做，但不灌数据」
        assertThat(seedAtMigration.learningEvents()).as("第 3 期新表不得自带数据").isZero();
        assertThat(seedAtMigration.preferences()).as("第 2 期偏好表不得自带数据").isZero();
        assertThat(seedAtMigration.scheduleSlots()).as("第 2 期课表不得自带数据").isZero();
        assertThat(seedAtMigration.courses()).isZero();
        assertThat(seedAtMigration.assignments()).isZero();
        assertThat(seedAtMigration.submissions()).isZero();

        // V1 里确实有 1 条管理员种子（属账号基线，不是业务演示数据）——
        // 断言「恰好 1」是为了让后续任何「顺手塞几个演示用户」的迁移立刻失败
        assertThat(seedAtMigration.users()).as("只应有 V1 的 admin 账号基线").isEqualTo(1);
    }

    /* ══════════════════════════════════════════════════════════════════
       二、成绩聚合 SQL（listCourseGrades）
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void listCourseGrades_narrowsDenominatorToGradedOnly() {
        UUID student = newStudent("it_grade_a");
        UUID other = newStudent("it_grade_b");
        UUID course = newCourse("IT101", "集成测试课程一");

        // 三份作业满分不同：100 / 50 / 200，合计 350
        UUID a1 = newAssignment(course, "作业一", "100");
        UUID a2 = newAssignment(course, "作业二", "50");
        UUID a3 = newAssignment(course, "作业三", "200");

        gradeSubmission(a1, student, "90");
        gradeSubmission(a2, student, "40");
        submit(a3, student);                       // 已提交、未批改

        // 另一名学生的成绩必须完全不影响本学生
        gradeSubmission(a1, other, "10");

        CourseGradeRecord result = only(profileRepository.listCourseGrades(student));

        assertThat(result.submittedCount()).isEqualTo(3);
        assertThat(result.gradedCount()).isEqualTo(2);
        assertThat(result.scoreSum()).isEqualByComparingTo("130");
        // 关键：分母只能是「已批改」那两份的满分 100+50=150，
        // 若误写 SUM(a.total_score) 会得到 350，均分被系统性压低到 37.14
        assertThat(result.totalSum()).isEqualByComparingTo("150");
        assertThat(result.averageScore()).isEqualByComparingTo("86.67");
    }

    @Test
    void listCourseGrades_courseWithoutGradedWorkYieldsZeroSumsAndNullAverage() {
        UUID student = newStudent("it_grade_c");
        UUID course = newCourse("IT102", "集成测试课程二");
        submit(newAssignment(course, "未批改作业", "100"), student);

        CourseGradeRecord result = only(profileRepository.listCourseGrades(student));

        // FILTER 命中空集时 SUM 返回 NULL —— COALESCE 必须把它落成 0，否则 BigDecimal 直接 NPE
        assertThat(result.scoreSum()).isEqualByComparingTo("0");
        assertThat(result.totalSum()).isEqualByComparingTo("0");
        // 而均分必须是 null 而不是 0：0 分与「尚无成绩」是两件事
        assertThat(result.averageScore()).isNull();
        assertThat(result.gradedCount()).isZero();
    }

    @Test
    void listCourseGrades_ordersByCourseNameUnderDeterministicCollation() {
        UUID student = newStudent("it_grade_order");
        String[] names = {"B 课程", "A 课程", "C 课程"};
        for (String name : names) {
            submit(newAssignment(newCourse("IT-" + name, name), "作业", "100"), student);
        }

        List<String> actual = profileRepository.listCourseGrades(student).stream()
                .map(CourseGradeRecord::courseName).toList();

        // locale 已钉成 C，故 UTF-8 字节序 == 码点序 == Java 的 String.compareTo 序
        List<String> expected = Arrays.stream(names).sorted().toList();
        assertThat(actual).isEqualTo(expected);
    }

    @Test
    void duplicateSubmissionIsRejectedByUniqueConstraint() {
        UUID student = newStudent("it_grade_dup");
        UUID assignment = newAssignment(newCourse("IT103", "集成测试课程三"), "作业", "100");

        submit(assignment, student);

        // edu_submission 上有 UNIQUE (assignment_id, student_id)：
        // 重复提交在库层就被挡住，聚合不可能把同一份作业算两次
        assertThatThrownBy(() -> submit(assignment, student))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(only(profileRepository.listCourseGrades(student)).submittedCount()).isEqualTo(1);
    }

    /* ══════════════════════════════════════════════════════════════════
       三、学习轨迹 SQL（record / listRecent）
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void record_usesClockTimestampSoSameTransactionEventsStayOrderable() {
        UUID student = newStudent("it_event_clock");
        UUID course = newCourse("IT201", "集成测试课程四");
        UUID assignment = newAssignment(course, "第 1 章作业", "100");

        // 同一事务内连写三条 —— 这正是 clock_timestamp() 存在的唯一理由：
        // 若用 NOW()（事务开始时刻），三条 created_at 会完全相同，倒序排列失去稳定次序
        tx.executeWithoutResult(status -> {
            learningEventRepository.record(student, LearningEventType.ASSIGNMENT_SUBMITTED, assignment);
            learningEventRepository.record(student, LearningEventType.ASSIGNMENT_GRADED, assignment);
            learningEventRepository.record(student, LearningEventType.ASSIGNMENT_SUBMITTED, assignment);
        });

        Integer distinctTimestamps = jdbc.queryForObject("""
                SELECT COUNT(DISTINCT created_at) FROM edu_learning_event WHERE user_id = ?
                """, Integer.class, student);

        assertThat(distinctTimestamps)
                .as("同一事务内仍取到多个时间戳 => 写入方用的是 clock_timestamp() 而非 NOW()")
                .isGreaterThan(1);

        List<LearningEventRecord> recent = learningEventRepository.listRecent(student, 20);
        assertThat(recent).hasSize(3);
        assertThat(recent).extracting(LearningEventRecord::createdAt)
                .isSortedAccordingTo(java.util.Comparator.reverseOrder());
    }

    @Test
    void listRecent_resolvesObjectTitleAndCourseFromLiveRows() {
        UUID student = newStudent("it_event_title");
        UUID course = newCourse("IT202", "集成测试课程五");
        UUID assignment = newAssignment(course, "第 2 章作业", "100");

        learningEventRepository.record(student, LearningEventType.ASSIGNMENT_SUBMITTED, assignment);

        LearningEventRecord event = only(learningEventRepository.listRecent(student, 20));

        // 标题 / 课程名来自 LEFT JOIN 现查，不是写入时冗余存下来的快照
        assertThat(event.objectTitle()).isEqualTo("第 2 章作业");
        assertThat(event.courseId()).isEqualTo(course);
        assertThat(event.courseName()).isEqualTo("集成测试课程五");
        assertThat(event.objectType()).isEqualTo("ASSIGNMENT");
        assertThat(event.eventType()).isEqualTo("ASSIGNMENT_SUBMITTED");
        assertThat(event.userId()).isEqualTo(student);
        assertThat(event.objectId()).isEqualTo(assignment);
    }

    @Test
    void listRecent_keepsHistoryWhenSourceObjectIsDeleted() {
        UUID student = newStudent("it_event_orphan");
        UUID course = newCourse("IT203", "集成测试课程六");
        UUID assignment = newAssignment(course, "将被删除的作业", "100");

        learningEventRepository.record(student, LearningEventType.ASSIGNMENT_SUBMITTED, assignment);
        assertThat(only(learningEventRepository.listRecent(student, 20)).objectTitle())
                .isEqualTo("将被删除的作业");

        // object_id 是弱引用、无外键：源对象被删除后轨迹必须保留（历史轨迹的语义）
        jdbc.update("DELETE FROM edu_assignment WHERE id = ?", assignment);

        LearningEventRecord after = only(learningEventRepository.listRecent(student, 20));
        assertThat(after.id()).isNotNull();
        assertThat(after.objectTitle())
                .as("解析不到标题时必须为 null，绝不能编造或残留旧标题")
                .isNull();

        // ⚠️ 已知取舍（此处刻意钉住现状，改动需先想清楚）：
        //    课程名是经由 edu_assignment 二次 JOIN 得到的，作业行没了，课程信息也就跟着丢了
        //    （尽管 edu_course 本身还在）。事件表本身不冗余存课程 —— 保住「改名不显示旧名」
        //    的同时牺牲了「作业删除后仍能显示课程」。要两全需在事件上另存 course_id 或改为软删除，
        //    均属表结构变更，不在第 3 期范围。
        assertThat(after.courseName()).isNull();
        assertThat(after.courseId()).isNull();
    }

    @Test
    void listRecent_respectsLimit() {
        UUID student = newStudent("it_event_limit");
        UUID assignment = newAssignment(newCourse("IT204", "集成测试课程七"), "作业", "100");

        for (int i = 0; i < 5; i++) {
            learningEventRepository.record(student, LearningEventType.ASSIGNMENT_SUBMITTED, assignment);
        }

        assertThat(learningEventRepository.listRecent(student, 2)).hasSize(2);
        assertThat(learningEventRepository.listRecent(student, 20)).hasSize(5);
    }

    @Test
    void createdAt_roundTripsSameInstantAcrossTimeZones() {
        UUID student = newStudent("it_event_tz");
        UUID id = UUID.randomUUID();
        OffsetDateTime probe = OffsetDateTime.of(2026, 3, 1, 12, 0, 0, 0, ZoneOffset.ofHours(8));

        jdbc.update("""
                INSERT INTO edu_learning_event (id, user_id, event_type, object_type, object_id, created_at)
                VALUES (?, ?, 'ASSIGNMENT_SUBMITTED', 'ASSIGNMENT', ?, ?)
                """, id, student, UUID.randomUUID(), Timestamp.from(probe.toInstant()));

        // Timestamp.from 会有纳秒→微秒截断，比较瞬时而非字面量
        OffsetDateTime back = jdbc.queryForObject(
                "SELECT created_at FROM edu_learning_event WHERE id = ?", OffsetDateTime.class, id);

        assertThat(back.toInstant()).isEqualTo(probe.toInstant());
    }

    /* ══════════════════════════════════════════════════════════════════
       四、Service 端到端（真实库上的完整链路）
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void summary_endToEndOverRealDatabase() {
        UUID student = newStudent("it_summary_main");

        UUID classId = newClass("ITC-1", "集成测试班");
        UUID c1 = newCourse("IT301", "深度学习");
        UUID c2 = newCourse("IT302", "机器学习");
        UUID c3 = newCourse("IT303", "计算机视觉");
        for (UUID course : List.of(c1, c2, c3)) {
            linkCourseToClass(course, classId);
        }
        enroll(classId, student);

        // 作业一 100 满分得 90；作业二 200 满分得 180；作业三已提交未批改
        UUID a1 = newAssignment(c1, "作业一", "100");
        UUID a2 = newAssignment(c1, "作业二", "200");
        UUID a3 = newAssignment(c2, "作业三", "100");
        gradeSubmission(a1, student, "90");
        gradeSubmission(a2, student, "180");
        submit(a3, student);

        learningEventRepository.record(student, LearningEventType.ASSIGNMENT_SUBMITTED, a1);
        learningEventRepository.record(student, LearningEventType.ASSIGNMENT_GRADED, a1);

        StudentProfileSummaryResponse response = service.summary(student);
        ScoreSummaryResponse score = response.score();

        // (90+180) / (100+200) × 100 = 90.00
        assertThat(score.averageScore()).isEqualByComparingTo("90.00");
        assertThat(score.gradedCourseCount()).isEqualTo(1);
        // 三张课程卡经由真实的「课程↔班级↔学生」可见性 SQL 数出来
        assertThat(score.enrolledCourseCount()).isEqualTo(3);
        assertThat(score.submissionCount()).isEqualTo(3);
        assertThat(score.gradedSubmissionCount()).isEqualTo(2);
        assertThat(score.pendingSubmissionCount()).isEqualTo(1);

        assertThat(response.studentId()).isEqualTo(student);

        // 「机器学习」只提交未批改，仍应出现在列表里（前端显示「暂无成绩」），
        // 而不是被隐藏 —— 同时它不计入 gradedCourseCount（上面断言为 1）。
        // 「按课程名升序」在 C 排序规则下 = UTF-8 字节序：机器学习(…9C…) < 深度学习(…B7…)
        assertThat(response.grades()).hasSize(2);

        CourseGradeResponse pending = response.grades().get(0);
        assertThat(pending.courseName()).isEqualTo("机器学习");
        assertThat(pending.submittedCount()).isEqualTo(1);
        assertThat(pending.gradedCount()).isZero();
        assertThat(pending.averageScore()).as("未批改不得记 0 分").isNull();

        CourseGradeResponse graded = response.grades().get(1);
        assertThat(graded.courseName()).isEqualTo("深度学习");
        assertThat(graded.submittedCount()).isEqualTo(2);
        assertThat(graded.gradedCount()).isEqualTo(2);
        assertThat(graded.averageScore()).isEqualByComparingTo("90.00");

        assertThat(response.events()).hasSize(2);
        assertThat(response.events().get(0).type()).isEqualTo("ASSIGNMENT_GRADED");
        assertThat(response.events().get(0).label()).isEqualTo("作业评分");
        assertThat(response.events().get(0).objectTitle()).isEqualTo("作业一");
        assertThat(response.events().get(0).courseName()).isEqualTo("深度学习");

        // GPA / 学分必须如实声明未接入，而不是用近似值冒充
        assertThat(response.notIntegrated()).hasSize(5);
        assertThat(response.notIntegrated().toString()).contains("GPA").contains("学分");
    }

    @Test
    void summary_studentWithNoWorkGetsNullAverageNotEmptyPage() {
        UUID student = newStudent("it_summary_empty");

        StudentProfileSummaryResponse response = service.summary(student);

        assertThat(response.score().averageScore()).isNull();
        assertThat(response.score().gradedCourseCount()).isZero();
        assertThat(response.score().enrolledCourseCount()).isZero();
        assertThat(response.grades()).isEmpty();
        assertThat(response.events()).isEmpty();
        assertThat(response.notIntegrated()).isNotEmpty();
    }

    @Test
    void summary_enrolledCourseCountHonoursClassMembershipVisibility() {
        UUID student = newStudent("it_summary_visibility");
        UUID classId = newClass("ITC-2", "集成测试班二");
        UUID attached = newCourse("IT401", "已绑定班级的课程");
        newCourse("IT402", "未绑定任何班级的课程");

        linkCourseToClass(attached, classId);
        enroll(classId, student);

        // IT402 没有绑到学生所在班级上，不得计入
        assertThat(courseRepository.listCoursesForStudent(student))
                .extracting(course -> course.code())
                .containsExactly("IT401")
                .doesNotContain("IT402");
        assertThat(service.summary(student).score().enrolledCourseCount()).isEqualTo(1);
    }

    /* ══════════════════════════════════════════════════════════════════
       五、归属校验（真实 IAM 表）
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void summary_rejectsNullOrUnknownOrNonStudent() {
        assertThatThrownBy(() -> service.summary(null))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        assertThatThrownBy(() -> service.summary(UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);

        UUID teacher = newTeacher("it_guard_teacher");
        assertThatThrownBy(() -> service.summary(teacher))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("不是学生");
    }

    @Test
    void summary_allowsMultiRoleUserHoldingStudentRole() {
        // V1 的 admin 账号同时持 student / teacher / admin 三种角色：
        // 校验口径是「是否包含学生角色」，故它是合法的被查对象 —— 此处钉住该行为
        UUID adminId = UUID.fromString("00000000-0000-0000-0000-000000000001");

        assertThat(iamRepository.findRoles(adminId)).contains(AuthRole.student);
        assertThat(service.summary(adminId).studentId()).isEqualTo(adminId);
    }

    /* ══════════════════════════════════════════════════════════════════
       夹具
       ══════════════════════════════════════════════════════════════════ */

    private static int count(String table) {
        Integer value = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        return value == null ? 0 : value;
    }

    private static UUID newUser(String username, String displayName, String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app_user (id, username, display_name_zh, status)
                VALUES (?, ?, ?, 'ACTIVE')
                """, id, username, displayName);
        jdbc.update("INSERT INTO app_user_role (user_id, role) VALUES (?, ?)", id, role);
        return id;
    }

    private static UUID newStudent(String username) {
        return newUser(username, "集成测试学生", "student");
    }

    private static UUID newTeacher(String username) {
        return newUser(username, "集成测试教师", "teacher");
    }

    private static UUID newCourse(String code, String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO edu_course (id, code, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                id, code, name);
        return id;
    }

    private static UUID newClass(String code, String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO edu_class (id, code, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                id, code, name);
        return id;
    }

    private static void linkCourseToClass(UUID courseId, UUID classId) {
        jdbc.update("""
                INSERT INTO edu_course_class (course_id, class_id, status) VALUES (?, ?, 'ACTIVE')
                """, courseId, classId);
    }

    private static void enroll(UUID classId, UUID studentId) {
        // status 默认是 INVITED_PENDING_STUDENT，可见性 SQL 只认 ACTIVE，必须显式写
        jdbc.update("""
                INSERT INTO edu_class_student (class_id, student_id, status) VALUES (?, ?, 'ACTIVE')
                """, classId, studentId);
    }

    private static UUID newAssignment(UUID courseId, String title, String totalScore) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO edu_assignment (id, course_id, title, type, total_score, status)
                VALUES (?, ?, ?, 'HOMEWORK', ?, 'PUBLISHED')
                """, id, courseId, title, new BigDecimal(totalScore));
        return id;
    }

    private static void submit(UUID assignmentId, UUID studentId) {
        jdbc.update("""
                INSERT INTO edu_submission (id, assignment_id, student_id, status)
                VALUES (?, ?, ?, 'SUBMITTED')
                """, UUID.randomUUID(), assignmentId, studentId);
    }

    private static void gradeSubmission(UUID assignmentId, UUID studentId, String score) {
        jdbc.update("""
                INSERT INTO edu_submission
                       (id, assignment_id, student_id, status, score, graded_at)
                VALUES (?, ?, ?, 'GRADED', ?, clock_timestamp())
                """, UUID.randomUUID(), assignmentId, studentId, new BigDecimal(score));
    }

    @Test
    void releasedExamGradesAreWeightedOnceAndKeptSeparateFromAssignments() {
        UUID student = newStudent("released-exam-student");
        UUID remaining = newStudent("released-exam-pending");
        UUID outsider = newStudent("released-exam-outsider");
        UUID course = newCourse("EX-PROFILE", "A-Exam");
        UUID otherCourse = newCourse("EX-ONLY", "B-Exam");
        UUID unavailableCourse = newCourse("EX-PRIVATE", "C-Exam");
        UUID firstClass = newClass("EX-CLASS-1", "一班");
        UUID secondClass = newClass("EX-CLASS-2", "二班");
        linkCourseToClass(course, firstClass);
        linkCourseToClass(course, secondClass);
        linkCourseToClass(otherCourse, firstClass);
        enroll(firstClass, student);
        enroll(secondClass, student);
        enroll(firstClass, remaining);
        gradeSubmission(newAssignment(course, "普通作业", "50"), student, "25");
        submit(newAssignment(course, "待批作业", "80"), student);

        UUID objective = newExam(course, "PUBLISHED", 20);
        // 历史客观成绩可以没有 attempt、graded_at 和逐题记录。
        examSubmission(objective, student, "AUTO_GRADED", 0);
        examSubmission(objective, remaining, "PENDING_REVIEW", null);
        examSubmission(objective, outsider, "AUTO_GRADED", 20);
        examSubmission(newExam(course, "CLOSED", 80), student, "GRADED", 75);
        examSubmission(newExam(course, "PUBLISHED", 60), student, "PENDING_REVIEW", 25);
        examSubmission(newExam(course, "PUBLISHED", 50), student, "SUBMITTED", null);
        examSubmission(newExam(course, "PUBLISHED", 90), student, "GRADED", null);
        examSubmission(newExam(course, "DRAFT", 40), student, "AUTO_GRADED", 40);
        examSubmission(newExam(otherCourse, "PUBLISHED", 25), student, "AUTO_GRADED", 0);
        examSubmission(newExam(unavailableCourse, "PUBLISHED", 70), student, "GRADED", 70);

        var summary = service.summary(student);
        assertThat(summary.score().averageScore()).isEqualByComparingTo("50");
        assertThat(summary.score().examGradedCount()).isEqualTo(3);
        assertThat(summary.score().examAverageScore()).isEqualByComparingTo("60.00");
        assertThat(summary.grades()).extracting(CourseGradeResponse::courseId).containsExactly(course);
        assertThat(summary.examGrades()).extracting(CourseExamGradeResponse::courseId)
                .containsExactly(course, otherCourse);
        var courseGrade = summary.examGrades().get(0);
        assertThat(courseGrade.gradedCount()).isEqualTo(2);
        assertThat(courseGrade.averageScore()).isEqualByComparingTo("75.00");
        assertThat(summary.examGrades().get(1).averageScore()).isEqualByComparingTo("0.00");
        var pending = service.summary(remaining);
        assertThat(pending.examGrades()).isEmpty();
        assertThat(pending.score().examGradedCount()).isZero();
        assertThat(pending.score().examAverageScore()).isNull();
        assertThat(service.summary(outsider).examGrades()).isEmpty();

        var rows = new AnalyticsRepository(jdbc).listGradebook(course);
        assertThat(rows).extracting(GradebookRow::studentId).containsExactlyInAnyOrder(student, remaining);
        var row = rows.stream().filter(item -> item.studentId().equals(student)).findFirst().orElseThrow();
        assertThat(row.submissionCount()).isEqualTo(2);
        assertThat(row.gradedCount()).isOne();
        assertThat(row.averageScore()).isEqualByComparingTo("25");
        assertThat(row.examGradedCount()).isEqualTo(courseGrade.gradedCount());
        assertThat(row.examAverageScore()).isEqualByComparingTo(courseGrade.averageScore());
        var pendingRow = rows.stream().filter(item -> item.studentId().equals(remaining)).findFirst().orElseThrow();
        assertThat(pendingRow.examGradedCount()).isZero();
        assertThat(pendingRow.examAverageScore()).isNull();
    }

    private static UUID newExam(UUID course, String status, int total) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO edu_exam(id,course_id,title,status,duration_minutes,total_score) VALUES(?,?,'考试',?,30,?)",
                id, course, status, total);
        return id;
    }

    private static void examSubmission(UUID exam, UUID student, String status, Integer score) {
        jdbc.update("INSERT INTO edu_exam_submission(id,exam_id,student_id,status,score) VALUES(?,?,?,?,?)",
                UUID.randomUUID(), exam, student, status, score);
    }

    private static <T> T only(List<T> list) {
        assertThat(list).as("夹具应恰好命中 1 行").hasSize(1);
        return list.get(0);
    }
}
