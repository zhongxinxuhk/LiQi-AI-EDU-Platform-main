package cn.sec.hn.lqedu.exam;

import cn.sec.hn.lqedu.iam.IamRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 考试模块的真实数据库集成测试（第 4 期子束 1）。
 *
 * <p>为什么需要它：可见性（课程 ↔ 班级绑定）、学生视角状态的时间窗推导、
 * 「缺考 → 已完成（无分）」与 CHECK / 唯一约束全是手写 SQL —— mock 掉 Repository
 * 就验证不到。这里用免 Docker 的嵌入式 PG 16.9 真实跑 {@code V1..V20} 迁移断言。
 *
 * <p>不违反「建表可做，但不灌数据」：所有夹具由用例在测试期写入，不进迁移脚本，
 * 也不写入任何被应用使用的库。
 */
class ExamDbIT {

    private static EmbeddedPostgres postgres;
    private static JdbcTemplate jdbc;
    private static ExamService service;

    private record SeedSnapshot(int exams, int questions, int submissions, int answers) {
    }

    /** 迁移刚跑完、本类尚未写入任何夹具时的行数快照。 */
    private static SeedSnapshot seedAtMigration;

    @BeforeAll
    static void startDatabaseAndRunMigrations() throws Exception {
        // locale 钉成 C：与容器生产一致，避免中文 ORDER BY 随宿主机排序规则漂移。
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

        // 必须在写入任何夹具之前采样：迁移不得自带本域的种子数据
        seedAtMigration = new SeedSnapshot(
                count("edu_exam"),
                count("edu_exam_question"),
                count("edu_exam_submission"),
                count("edu_exam_answer"));

        service = new ExamService(new ExamRepository(jdbc), new IamRepository(jdbc));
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
    void migrationsCarryNoExamData() {
        assertThat(seedAtMigration.exams()).isZero();
        assertThat(seedAtMigration.questions()).isZero();
        assertThat(seedAtMigration.submissions()).isZero();
        assertThat(seedAtMigration.answers()).isZero();
    }

    /* ══════════════════════════════════════════════════════════════════
       二、可见性：课程 ↔ 班级绑定 + 非 DRAFT + 去重
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void list_filtersByCourseClassBindingAndHidesDrafts() {
        UUID student = newStudent("exam-visible-student");
        UUID teacher = newTeacher("exam-visible-teacher");
        UUID course = newCourse("EXAM-C1", "考试可见性课程");
        UUID classId = newClass("EXAM-K1", "考试可见性班级");
        linkCourseToClass(course, classId);
        enroll(classId, student);

        UUID visible = newExam(course, teacher, "可见的正式考试", "PUBLISHED", "-1 hour", "+2 hours");
        newExam(course, teacher, "草稿考试", "DRAFT", "-1 hour", "+2 hours");

        // 另一门课没有绑定到该学生的任何班级
        UUID otherCourse = newCourse("EXAM-C2", "无关课程");
        UUID otherClass = newClass("EXAM-K2", "无关班级");
        linkCourseToClass(otherCourse, otherClass);
        newExam(otherCourse, teacher, "不相关考试", "PUBLISHED", "-1 hour", "+2 hours");

        StudentExamsResponse response = service.studentExams(student);

        assertThat(response.studentId()).isEqualTo(student);
        assertThat(response.exams()).extracting(ExamItemResponse::id).containsExactly(visible);
    }

    @Test
    void list_deduplicatesWhenStudentIsInTwoBoundClasses() {
        UUID student = newStudent("exam-dedupe-student");
        UUID teacher = newTeacher("exam-dedupe-teacher");
        UUID course = newCourse("EXAM-C3", "去重测试课程");
        UUID classA = newClass("EXAM-K3", "去重班级 A");
        UUID classB = newClass("EXAM-K4", "去重班级 B");
        linkCourseToClass(course, classA);
        linkCourseToClass(course, classB);
        enroll(classA, student);
        enroll(classB, student);
        newExam(course, teacher, "唯一一场考试", "PUBLISHED", "-1 hour", "+1 hour");

        StudentExamsResponse response = service.studentExams(student);

        assertThat(response.exams()).hasSize(1);
    }

    /* ══════════════════════════════════════════════════════════════════
       三、学生视角状态推导（时间窗 + 本人提交）
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void list_derivesStatusFromWindowAndSubmission() {
        UUID student = newStudent("exam-status-student");
        UUID teacher = newTeacher("exam-status-teacher");
        UUID course = newCourse("EXAM-C5", "状态推导课程");
        UUID classId = newClass("EXAM-K5", "状态推导班级");
        linkCourseToClass(course, classId);
        enroll(classId, student);

        newExam(course, teacher, "未来开考", "PUBLISHED", "+1 day", "+2 days");
        newExam(course, teacher, "窗口内未交", "PUBLISHED", "-1 hour", "+1 hour");
        UUID grading = newExam(course, teacher, "已交未判", "PUBLISHED", "-2 hours", "+1 hour");
        submitPending(grading, student);
        UUID completed = newExam(course, teacher, "已判分", "PUBLISHED", "-3 hours", "-1 hour");
        submitGraded(completed, student, "87");
        newExam(course, teacher, "缺考", "PUBLISHED", "-3 hours", "-2 hours");
        newExam(course, teacher, "已关闭", "CLOSED", "-3 hours", "-1 hour");

        StudentExamsResponse response = service.studentExams(student);

        // 排序：进行中最前，其次即将开始 / 待评分 / 已完成三档
        assertThat(response.exams()).extracting(ExamItemResponse::status).containsExactly(
                "IN_PROGRESS", "UPCOMING", "GRADING", "COMPLETED", "COMPLETED", "COMPLETED");

        assertThat(examBy(response, "未来开考").status()).isEqualTo("UPCOMING");
        assertThat(examBy(response, "窗口内未交").status()).isEqualTo("IN_PROGRESS");
        assertThat(examBy(response, "已交未判").status()).isEqualTo("GRADING");

        ExamItemResponse graded = examBy(response, "已判分");
        assertThat(graded.status()).isEqualTo("COMPLETED");
        assertThat(graded.score()).isEqualByComparingTo("87");

        ExamItemResponse missed = examBy(response, "缺考");
        assertThat(missed.status()).isEqualTo("COMPLETED");
        assertThat(missed.score()).isNull();

        assertThat(examBy(response, "已关闭").status()).isEqualTo("COMPLETED");
    }

    /* ══════════════════════════════════════════════════════════════════
       四、约束：题型白名单、分值 > 0、无重考（(exam_id, student_id) 唯一）
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void constraints_rejectInvalidQuestionTypeAndDuplicateSubmission() {
        UUID student = newStudent("exam-constraint-student");
        UUID teacher = newTeacher("exam-constraint-teacher");
        UUID course = newCourse("EXAM-C9", "约束测试课程");
        UUID classId = newClass("EXAM-K9", "约束测试班级");
        linkCourseToClass(course, classId);
        enroll(classId, student);
        UUID exam = newExam(course, teacher, "约束测试考试", "PUBLISHED", "-1 hour", "+1 hour");

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO edu_exam_question (id, exam_id, question_type, stem, score)
                VALUES (?, ?, 'ESSAY', '题干', 5)
                """, UUID.randomUUID(), exam))
                .isInstanceOf(DataAccessException.class);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO edu_exam_question (id, exam_id, question_type, stem, score)
                VALUES (?, ?, 'SINGLE_CHOICE', '题干', 0)
                """, UUID.randomUUID(), exam))
                .isInstanceOf(DataAccessException.class);

        submitGraded(exam, student, "60");
        assertThatThrownBy(() -> submitGraded(exam, student, "70"))
                .isInstanceOf(DataAccessException.class);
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

    private static UUID newExam(UUID courseId, UUID teacherId, String title, String status,
                                String startOffset, String endOffset) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO edu_exam"
                        + " (id, course_id, title, status, start_at, end_at, duration_minutes, total_score, created_by)"
                        + " VALUES (?, ?, ?, ?, NOW() + INTERVAL '" + startOffset + "',"
                        + " NOW() + INTERVAL '" + endOffset + "', 60, 100, ?)",
                id, courseId, title, status, teacherId);
        return id;
    }

    private static void submitPending(UUID examId, UUID studentId) {
        jdbc.update("""
                INSERT INTO edu_exam_submission (id, exam_id, student_id, status)
                VALUES (?, ?, ?, 'SUBMITTED')
                """, UUID.randomUUID(), examId, studentId);
    }

    private static void submitGraded(UUID examId, UUID studentId, String score) {
        jdbc.update("""
                INSERT INTO edu_exam_submission (id, exam_id, student_id, status, score, graded_at)
                VALUES (?, ?, ?, 'GRADED', ?, clock_timestamp())
                """, UUID.randomUUID(), examId, studentId, new BigDecimal(score));
    }

    private static ExamItemResponse examBy(StudentExamsResponse response, String title) {
        return response.exams().stream()
                .filter(item -> item.title().equals(title))
                .findFirst()
                .orElseThrow();
    }
}
