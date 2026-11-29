package cn.sec.hn.lqedu.exam;

import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.*;
import cn.sec.hn.lqedu.notification.NotificationRepository;
import cn.sec.hn.lqedu.notification.NotificationService;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.http.HttpStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static cn.sec.hn.lqedu.exam.ExamWorkflowDto.*;

class ExamWorkflowDbIT {
    static EmbeddedPostgres pg;
    static JdbcTemplate jdbc;
    static ExamWorkflowService service;
    static NotificationService notifications;
    static UUID legacyExam,legacyStudent,legacySubmitted;
    UUID teacher,student,course;
    @BeforeAll static void database() throws Exception {
        pg=EmbeddedPostgres.builder().setPort(0).setLocaleConfig("locale","C").start();
        var ds=pg.getPostgresDatabase();jdbc=new JdbcTemplate(ds);
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").target("28").load().migrate();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM edu_exam_attempt",Integer.class)).isZero();
        // 从真实 V28 数据升级，确保旧逾期尝试不会被自动补交空卷。
        UUID oldCourse=UUID.randomUUID();legacyExam=UUID.randomUUID();
        legacyStudent=user("student");legacySubmitted=user("student");
        jdbc.update("INSERT INTO edu_course(id,code,name,status) VALUES(?,?,?,'ACTIVE')",oldCourse,oldCourse.toString(),"升级前课程");
        jdbc.update("INSERT INTO edu_exam(id,course_id,title,status,start_at,end_at,duration_minutes,total_score) VALUES(?,?,?,'PUBLISHED',now()-interval '2 hours',now()-interval '1 hour',30,10)",
                legacyExam,oldCourse,"升级前考试");
        for(var oldStudent:List.of(legacyStudent,legacySubmitted)) jdbc.update(
                "INSERT INTO edu_exam_attempt(exam_id,student_id,started_at,deadline_at) VALUES(?,?,now()-interval '2 hours',now()-interval '1 hour')",legacyExam,oldStudent);
        jdbc.update("INSERT INTO edu_exam_submission(id,exam_id,student_id,status,score) VALUES(?,?,?,'AUTO_GRADED',10)",UUID.randomUUID(),legacyExam,legacySubmitted);
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").load().migrate();
        var courses=new CourseRepository(jdbc);
        notifications=new NotificationService(new NotificationRepository(jdbc),courses);
        var target=new ExamWorkflowService(new ExamWorkflowRepository(jdbc),courses,new IamRepository(jdbc),notifications);
        var factory=new ProxyFactory(target);
        factory.addAdvice(new TransactionInterceptor(new DataSourceTransactionManager(ds),new AnnotationTransactionAttributeSource()));
        service=(ExamWorkflowService)factory.getProxy();
    }
    @AfterAll static void stop() throws Exception { if(pg!=null)pg.close(); }
    @BeforeEach void seed() {
        teacher=user("teacher");student=user("student");course=UUID.randomUUID();UUID cl=UUID.randomUUID();
        jdbc.update("INSERT INTO edu_course(id,code,name,status) VALUES(?,?,?,'ACTIVE')",course,course.toString(),"考试测试课程");
        jdbc.update("INSERT INTO edu_course_teacher(course_id,teacher_id,status) VALUES(?,?,'ACTIVE')",course,teacher);
        jdbc.update("INSERT INTO edu_class(id,code,name,status) VALUES(?,?,?,'ACTIVE')",cl,cl.toString(),"考试测试班");
        jdbc.update("INSERT INTO edu_course_class(course_id,class_id,status) VALUES(?,?,'ACTIVE')",course,cl);
        jdbc.update("INSERT INTO edu_class_student(class_id,student_id,status) VALUES(?,?,'ACTIVE')",cl,student);
    }
    static UUID user(String role) {
        UUID id=UUID.randomUUID();jdbc.update("INSERT INTO app_user(id,username) VALUES(?,?)",id,id.toString());
        jdbc.update("INSERT INTO app_user_role(user_id,role) VALUES(?,?)",id,role);return id;
    }
    Create input(List<QuestionInput> questions) {
        return new Create(course,"测试考试","规则",OffsetDateTime.now().minusMinutes(1),OffsetDateTime.now().plusHours(1),30,questions);
    }
    QuestionInput q(String type,List<String> reference) {
        return new QuestionInput(type,"题目",type.endsWith("CHOICE")?List.of("甲","乙","丙"):List.of(),reference,new BigDecimal("10.00"));
    }
    UUID published(List<QuestionInput> questions) {
        UUID id=service.create(teacher,input(questions)).exam().id();service.publish(teacher,id);return id;
    }
    Submit answers(StudentView view,List<List<String>> values) {
        List<AnswerInput> list=new ArrayList<>();
        for(int i=0;i<values.size();i++)list.add(new AnswerInput(view.questions().get(i).id(),values.get(i)));
        return new Submit(list);
    }
    void status(Runnable action,HttpStatus code) {
        assertThatThrownBy(action::run).isInstanceOf(ApiException.class).extracting(e->((ApiException)e).status()).isEqualTo(code);
    }
    @Test void objectiveLifecycleDoesNotLeakReferencesAndGradesActualAnswers() throws Exception {
        UUID id=service.create(teacher,input(List.of(q("SINGLE_CHOICE",List.of("1")),q("MULTIPLE_CHOICE",List.of("0","2")),
                q("TRUE_FALSE",List.of("false")),q("FILL_BLANK",List.of("答案","二"))))).exam().id();
        status(()->service.studentDetail(student,id),HttpStatus.NOT_FOUND);
        service.publish(teacher,id);
        assertThat(service.studentDetail(student,id).questions()).isEmpty();
        StudentView view=service.start(student,id);
        assertThat(service.start(student,id).attempt()).isEqualTo(view.attempt());
        assertThat(view.attempt().deadlineAt()).isEqualTo(view.attempt().startedAt().plusMinutes(30));
        var json=new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules().writeValueAsString(view.questions());
        assertThat(json).doesNotContain("referenceAnswer");
        var result=service.submit(student,id,answers(view,List.of(List.of("1"),List.of("2","0"),List.of("true"),List.of(" 答案 ","二"))));
        assertThat(result.result().score()).isEqualByComparingTo("30.00");
        assertThat(result.result().status()).isEqualTo("AUTO_GRADED");
        assertThat(service.teacherDetail(teacher,id).submissions()).hasSize(1);
        assertThat(service.teacherList(teacher,Integer.MAX_VALUE,100)).isEmpty();
        status(()->service.submit(student,id,new Submit(List.of())),HttpStatus.CONFLICT);
        status(()->service.publish(teacher,id),HttpStatus.CONFLICT);
        assertThat(notifications.listForStudent(student,1,10).items()).singleElement().satisfies(message -> {
            assertThat(message.recipientId()).isEqualTo(student);
            assertThat(message.type()).isEqualTo("GRADE");
            assertThat(message.senderId()).isNull();
            assertThat(message.link()).isEqualTo("/student/exam/" + id);
            assertThat(message.content()).contains(result.exam().title());
            assertThat(message.unread()).isTrue();
            UUID otherStudent=user("student");
            status(()->notifications.getForStudent(otherStudent,message.id()),HttpStatus.FORBIDDEN);
            status(()->notifications.markRead(otherStudent,message.id()),HttpStatus.FORBIDDEN);
        });
    }
    @Test void programmingAndSubjectiveRemainPendingWithoutFabricatedTotal() {
        UUID id=published(List.of(q("TRUE_FALSE",List.of("true")),q("PROGRAMMING",List.of()),q("SUBJECTIVE",List.of())));
        StudentView view=service.start(student,id);
        Result result=service.submit(student,id,answers(view,List.of(List.of("true"),List.of("x".repeat(500)),List.of("正文")))).result();
        assertThat(result.score()).isNull();assertThat(result.status()).isEqualTo("PENDING_REVIEW");
        assertThat(result.answers().get(0).score()).isEqualByComparingTo("10");
        assertThat(result.answers().get(1).score()).isNull();
    }
    @Test void ownershipDraftAndMembershipAreEnforced() {
        UUID id=published(List.of(q("TRUE_FALSE",List.of("true"))));
        UUID otherTeacher=user("teacher"),otherStudent=user("student");
        status(()->service.create(otherTeacher,input(List.of(q("TRUE_FALSE",List.of("true"))))),HttpStatus.FORBIDDEN);
        status(()->service.teacherDetail(otherTeacher,id),HttpStatus.NOT_FOUND);
        status(()->service.start(otherStudent,id),HttpStatus.NOT_FOUND);
        status(()->service.teacherDetail(student,id),HttpStatus.FORBIDDEN);
        status(()->service.submit(student,id,new Submit(List.of())),HttpStatus.CONFLICT);
    }
    @Test void serverEnforcesWindowDurationAndNoTimerReset() {
        UUID id=published(List.of(q("TRUE_FALSE",List.of("true"))));
        jdbc.update("UPDATE edu_exam SET start_at=now()+interval '10 minutes' WHERE id=?",id);
        status(()->service.start(student,id),HttpStatus.CONFLICT);
        jdbc.update("UPDATE edu_exam SET start_at=now()-interval '10 minutes',end_at=now()+interval '2 minutes' WHERE id=?",id);
        var view=service.start(student,id);
        assertThat(view.attempt().deadlineAt()).isEqualTo(view.exam().endAt());
        jdbc.update("UPDATE edu_exam_attempt SET started_at=now()-interval '32 minutes',deadline_at=now()-interval '2 minutes' WHERE exam_id=?",id);
        status(()->service.start(student,id),HttpStatus.CONFLICT);
        status(()->service.submit(student,id,new Submit(List.of())),HttpStatus.CONFLICT);
        assertThat(service.studentDetail(student,id).questions()).isEmpty();
    }
    @Test void invalidOrForgedAnswersCannotProducePartialSubmission() {
        UUID id=published(List.of(q("SINGLE_CHOICE",List.of("0"))));
        var view=service.start(student,id);UUID qid=view.questions().get(0).id();
        status(()->service.submit(student,id,new Submit(List.of(new AnswerInput(UUID.randomUUID(),List.of("0"))))),HttpStatus.BAD_REQUEST);
        status(()->service.submit(student,id,new Submit(List.of(new AnswerInput(qid,List.of("0")),new AnswerInput(qid,List.of("1"))))),HttpStatus.BAD_REQUEST);
        status(()->service.submit(student,id,answers(view,List.of(List.of("19")))),HttpStatus.BAD_REQUEST);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM edu_exam_submission WHERE exam_id=?",Integer.class,id)).isZero();
        assertThat(service.submit(student,id,new Submit(List.of())).result().score()).isEqualByComparingTo("0");
    }
    @Test void concurrentSubmissionsHaveOneWinner() throws Exception {
        UUID id=published(List.of(q("TRUE_FALSE",List.of("true"))));
        Submit body=answers(service.start(student,id),List.of(List.of("true")));
        ExecutorService pool=Executors.newFixedThreadPool(2);CountDownLatch gate=new CountDownLatch(1);
        Callable<Integer> action=()->{gate.await();try {service.submit(student,id,body);return 200;}catch(ApiException e){return e.status().value();}};
        try {
            Future<Integer> a=pool.submit(action),b=pool.submit(action);gate.countDown();
            assertThat(List.of(a.get(15,TimeUnit.SECONDS),b.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(200,409);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM edu_exam_submission WHERE exam_id=?",Integer.class,id)).isEqualTo(1);
        } finally {pool.shutdownNow();}
    }
    @Test void failedAnswerWriteRollsBackSubmission() {
        UUID id=published(List.of(q("TRUE_FALSE",List.of("true"))));
        Submit body=answers(service.start(student,id),List.of(List.of("true")));
        jdbc.execute("ALTER TABLE edu_exam_answer ADD CONSTRAINT test_reject_answer CHECK (answer <> '[\"true\"]'::jsonb) NOT VALID");
        try {
            assertThatThrownBy(()->service.submit(student,id,body)).isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM edu_exam_submission WHERE exam_id=?",Integer.class,id)).isZero();
        } finally {jdbc.execute("ALTER TABLE edu_exam_answer DROP CONSTRAINT test_reject_answer");}
        assertThat(service.submit(student,id,body).result().score()).isEqualByComparingTo("10");
    }
    @Test void manualReviewPublishesRealTotalAndKeepsObjectiveScore() {
        UUID id=published(List.of(q("TRUE_FALSE",List.of("true")),q("SUBJECTIVE",List.of()),q("PROGRAMMING",List.of())));
        var view=service.start(student,id);
        service.submit(student,id,answers(view,List.of(List.of("true"),List.of("说明"),List.of("print(1)"))));
        Review body=new Review(List.of(new ReviewScore(view.questions().get(1).id(),new BigDecimal("6.25")),new ReviewScore(view.questions().get(2).id(),BigDecimal.ZERO)));
        status(()->service.review(user("teacher"),id,student,body),HttpStatus.NOT_FOUND);
        status(()->service.reviewDetail(student,id,student),HttpStatus.FORBIDDEN);
        status(()->service.reviewDetail(teacher,id,UUID.randomUUID()),HttpStatus.NOT_FOUND);
        assertThat(notifications.unreadCount(student)).isZero();
        var graded=service.review(teacher,id,student,body).result();
        assertThat(graded.status()).isEqualTo("GRADED");assertThat(graded.score()).isEqualByComparingTo("16.25");
        assertThat(graded.answers().get(0).score()).isEqualByComparingTo("10");
        assertThat(service.studentDetail(student,id).result().score()).isEqualByComparingTo("16.25");
        assertThat(jdbc.queryForObject("SELECT graded_by FROM edu_exam_submission WHERE id=?",UUID.class,graded.id())).isEqualTo(teacher);
        status(()->service.review(teacher,id,student,body),HttpStatus.CONFLICT);
        assertThat(notifications.unreadCount(student)).isEqualTo(1);
    }
    @Test void reviewRejectsForgedMissingDuplicateAndOutOfRangeScores() {
        UUID id=published(List.of(q("TRUE_FALSE",List.of("true")),q("SUBJECTIVE",List.of())));
        var view=service.start(student,id);service.submit(student,id,new Submit(List.of()));
        UUID manual=view.questions().get(1).id();
        for(var value:List.of(new BigDecimal("-1"),new BigDecimal("10.01"),new BigDecimal("0.001")))
            status(()->service.review(teacher,id,student,new Review(List.of(new ReviewScore(manual,value)))),HttpStatus.BAD_REQUEST);
        status(()->service.review(teacher,id,student,new Review(List.of())),HttpStatus.BAD_REQUEST);
        status(()->service.review(teacher,id,student,new Review(List.of(new ReviewScore(view.questions().get(0).id(),BigDecimal.ONE)))),HttpStatus.BAD_REQUEST);
        status(()->service.review(teacher,id,student,new Review(List.of(new ReviewScore(manual,BigDecimal.ONE),new ReviewScore(manual,BigDecimal.ONE)))),HttpStatus.BAD_REQUEST);
        assertThat(service.studentDetail(student,id).result().score()).isNull();
    }
    @Test void failedReviewRollsBackAnswerScores() {
        UUID id=published(List.of(q("SUBJECTIVE",List.of())));var view=service.start(student,id);
        var submitted=service.submit(student,id,new Submit(List.of())).result();
        Review body=new Review(List.of(new ReviewScore(view.questions().get(0).id(),BigDecimal.ONE)));
        jdbc.execute("ALTER TABLE edu_exam_submission ADD CONSTRAINT test_reject_review CHECK (status <> 'GRADED') NOT VALID");
        try {
            assertThatThrownBy(()->service.review(teacher,id,student,body)).isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(jdbc.queryForObject("SELECT score FROM edu_exam_answer WHERE submission_id=?",BigDecimal.class,submitted.id())).isNull();
            assertThat(service.studentDetail(student,id).result().status()).isEqualTo("PENDING_REVIEW");
        } finally {jdbc.execute("ALTER TABLE edu_exam_submission DROP CONSTRAINT test_reject_review");}
    }
    @Test void concurrentReviewsHaveOneWinner() throws Exception {
        UUID id=published(List.of(q("SUBJECTIVE",List.of())));var view=service.start(student,id);service.submit(student,id,new Submit(List.of()));
        Review body=new Review(List.of(new ReviewScore(view.questions().get(0).id(),BigDecimal.ONE)));
        ExecutorService pool=Executors.newFixedThreadPool(2);CountDownLatch gate=new CountDownLatch(1);
        Callable<Integer> action=()->{gate.await();try{service.review(teacher,id,student,body);return 200;}catch(ApiException e){return e.status().value();}};
        try {var a=pool.submit(action);var b=pool.submit(action);gate.countDown();assertThat(List.of(a.get(15,TimeUnit.SECONDS),b.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(200,409);}
        finally {pool.shutdownNow();}
        assertThat(notifications.unreadCount(student)).isEqualTo(1);
    }
    @Test void notificationFailureRollsBackGradeAndRetryNotifiesOnce() {
        UUID auto=published(List.of(q("TRUE_FALSE",List.of("true"))));
        service.start(student,auto);
        UUID manual=published(List.of(q("SUBJECTIVE",List.of())));
        var view=service.start(student,manual);
        service.submit(student,manual,new Submit(List.of()));
        var review=new Review(List.of(new ReviewScore(view.questions().get(0).id(),BigDecimal.ONE)));
        jdbc.execute("ALTER TABLE edu_notification ADD CONSTRAINT test_reject_grade_notice CHECK (type <> 'GRADE') NOT VALID");
        try {
            assertThatThrownBy(()->service.submit(student,auto,new Submit(List.of()))).isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(service.studentDetail(student,auto).result()).isNull();
            assertThatThrownBy(()->service.review(teacher,manual,student,review)).isInstanceOf(org.springframework.dao.DataAccessException.class);
            var pending=service.studentDetail(student,manual).result();
            assertThat(pending.status()).isEqualTo("PENDING_REVIEW");
            assertThat(pending.score()).isNull();
            assertThat(pending.answers().get(0).score()).isNull();
            assertThat(notifications.unreadCount(student)).isZero();
        } finally {
            jdbc.execute("ALTER TABLE edu_notification DROP CONSTRAINT test_reject_grade_notice");
        }
        service.submit(student,auto,new Submit(List.of()));
        service.review(teacher,manual,student,review);
        assertThat(notifications.unreadCount(student)).isEqualTo(2);
    }
    @Test void invalidPaperRejectedBeforeWriting() {
        status(()->service.create(teacher,input(List.of(q("TRUE_FALSE",List.of("yes"))))),HttpStatus.BAD_REQUEST);
        status(()->service.create(teacher,input(List.of(q("SINGLE_CHOICE",List.of("3"))))),HttpStatus.BAD_REQUEST);
        status(()->service.create(teacher,input(List.of())),HttpStatus.BAD_REQUEST);
        assertThat(service.teacherList(teacher,1,20)).isEmpty();
    }
    void expire(UUID id) {
        jdbc.update("UPDATE edu_exam_attempt SET started_at=now()-interval '32 minutes',deadline_at=now()-interval '2 minutes' WHERE exam_id=?",id);
    }
    @Test void upgradeDoesNotRetroactivelySubmitLegacyAttemptsOrChangeExistingGrades() {
        var repository=new ExamWorkflowRepository(jdbc);
        assertThat(repository.attempt(legacyExam,legacyStudent).autoSubmitEnabled()).isFalse();
        assertThat(repository.dueAttempts(100)).doesNotContain(new DueAttempt(legacyExam,legacyStudent));
        assertThat(service.autoSubmit(legacyExam,legacyStudent)).isFalse();
        assertThat(repository.result(legacyExam,legacyStudent)).isNull();
        assertThat(repository.result(legacyExam,legacySubmitted).score()).isEqualByComparingTo("10");
        assertThat(jdbc.queryForObject("SELECT completed_at FROM edu_exam_attempt WHERE exam_id=? AND student_id=?",OffsetDateTime.class,legacyExam,legacySubmitted)).isNotNull();
    }
    @Test void legacyActiveAttemptOptsIntoTimeoutCollectionOnlyAfterSuccessfulSave() {
        UUID id=published(List.of(q("TRUE_FALSE",List.of("true"))));
        var view=service.start(student,id);
        assertThat(view.attempt().autoSubmitEnabled()).isTrue();
        jdbc.update("UPDATE edu_exam_attempt SET auto_submit_enabled=FALSE WHERE exam_id=?",id);
        assertThat(service.studentDetail(student,id).attempt().autoSubmitEnabled()).isFalse();
        service.saveDraft(student,id,new SaveDraft(0L,answers(view,List.of(List.of("true"))).answers()));
        assertThat(service.studentDetail(student,id).attempt().autoSubmitEnabled()).isTrue();
        expire(id);assertThat(service.autoSubmit(id,student)).isTrue();
        assertThat(service.studentDetail(student,id).result().score()).isEqualByComparingTo("10");
    }
    @Test void draftSurvivesReloadWithoutResettingTimerOrLosingCodeWhitespace() {
        UUID id=published(List.of(q("PROGRAMMING",List.of()),q("TRUE_FALSE",List.of("true"))));
        var view=service.start(student,id);
        var input=answers(view,List.of(List.of("  def f():\n    return 1\n"),List.of("true"))).answers();
        var draft=service.saveDraft(student,id,new SaveDraft(0L,input));
        assertThat(draft.revision()).isEqualTo(1);
        assertThat(draft.savedAt()).isNotNull();
        var reloaded=service.studentDetail(student,id);
        assertThat(reloaded.draft()).isEqualTo(draft);
        assertThat(reloaded.attempt()).isEqualTo(view.attempt());
        assertThat(service.start(student,id).draft()).isEqualTo(draft);
        var result=service.submit(student,id,new Submit(1L,input)).result();
        assertThat(result.answers().get(0).answer()).containsExactly("  def f():\n    return 1\n");
        assertThat(result.submissionSource()).isEqualTo("MANUAL");
        assertThat(service.studentDetail(student,id).draft()).isNull();
        status(()->service.saveDraft(student,id,new SaveDraft(1L,input)),HttpStatus.CONFLICT);
    }
    @Test void draftsEnforceIdentityMembershipAttemptAndVersion() {
        UUID id=published(List.of(q("TRUE_FALSE",List.of("true"))));
        var empty=new SaveDraft(0L,List.of());
        status(()->service.saveDraft(student,id,empty),HttpStatus.CONFLICT);
        status(()->service.saveDraft(user("student"),id,empty),HttpStatus.NOT_FOUND);
        status(()->service.saveDraft(teacher,id,empty),HttpStatus.FORBIDDEN);
        var view=service.start(student,id);
        status(()->service.saveDraft(student,id,new SaveDraft(null,List.of())),HttpStatus.BAD_REQUEST);
        status(()->service.saveDraft(student,id,new SaveDraft(0L,List.of(new AnswerInput(UUID.randomUUID(),List.of())))),HttpStatus.BAD_REQUEST);
        status(()->service.saveDraft(student,id,new SaveDraft(0L,answers(view,List.of(List.of("invalid"))).answers())),HttpStatus.BAD_REQUEST);
        assertThat(service.studentDetail(student,id).draft().revision()).isZero();
        var saved=service.saveDraft(student,id,new SaveDraft(0L,answers(view,List.of(List.of("true"))).answers()));
        status(()->service.saveDraft(student,id,empty),HttpStatus.CONFLICT);
        status(()->service.submit(student,id,new Submit(List.of())),HttpStatus.CONFLICT);
        assertThat(service.studentDetail(student,id).draft()).isEqualTo(saved);
        expire(id);
        status(()->service.saveDraft(student,id,new SaveDraft(1L,List.of())),HttpStatus.CONFLICT);
        assertThat(service.studentDetail(student,id).draft()).isEqualTo(saved);
    }
    @Test void concurrentDraftSavesRejectStaleTabInsteadOfOverwriting() throws Exception {
        UUID id=published(List.of(q("TRUE_FALSE",List.of("true"))));
        var view=service.start(student,id);
        ExecutorService pool=Executors.newFixedThreadPool(2);CountDownLatch gate=new CountDownLatch(1);
        Callable<Integer> action=()->{gate.await();try{service.saveDraft(student,id,new SaveDraft(0L,answers(view,List.of(List.of("true"))).answers()));return 200;}catch(ApiException e){return e.status().value();}};
        try {
            var a=pool.submit(action);var b=pool.submit(action);gate.countDown();
            assertThat(List.of(a.get(15,TimeUnit.SECONDS),b.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(200,409);
            assertThat(service.studentDetail(student,id).draft().revision()).isEqualTo(1);
        } finally {pool.shutdownNow();}
    }
    @Test void backgroundWorkerSubmitsSavedAnswersWithoutBrowserAndKeepsManualReview() {
        UUID id=published(List.of(q("TRUE_FALSE",List.of("true")),q("SUBJECTIVE",List.of())));
        var view=service.start(student,id);
        service.saveDraft(student,id,new SaveDraft(0L,answers(view,List.of(List.of("true"),List.of("真实论述"))).answers()));
        assertThat(service.autoSubmit(id,student)).isFalse();
        expire(id);
        var deadline=service.studentDetail(student,id).attempt().deadlineAt();
        // 新建 worker 模拟进程重启，任务从数据库扫描恢复，不依赖浏览器或内存队列。
        new ExamAutoSubmitJob(new ExamWorkflowRepository(jdbc),service).runBatch();
        var result=service.studentDetail(student,id).result();
        assertThat(result.submissionSource()).isEqualTo("TIMEOUT");
        assertThat(result.submittedAt()).isEqualTo(deadline);
        assertThat(result.status()).isEqualTo("PENDING_REVIEW");
        assertThat(result.score()).isNull();
        assertThat(result.answers().get(0).score()).isEqualByComparingTo("10");
        assertThat(result.answers().get(1).answer()).containsExactly("真实论述");
        assertThat(notifications.unreadCount(student)).isZero();
        var reviewed=service.review(teacher,id,student,new Review(List.of(new ReviewScore(view.questions().get(1).id(),new BigDecimal("8")))));
        assertThat(reviewed.result().score()).isEqualByComparingTo("18");
        assertThat(reviewed.result().submissionSource()).isEqualTo("TIMEOUT");
        assertThat(service.autoSubmit(id,student)).isFalse();
        assertThat(notifications.unreadCount(student)).isEqualTo(1);
    }
    @Test void overdueUnansweredAttemptIsCollectedButUnstartedStudentIsNotSubmitted() {
        UUID id=published(List.of(q("TRUE_FALSE",List.of("true"))));
        assertThat(service.autoSubmit(id,student)).isFalse();
        assertThat(service.studentDetail(student,id).result()).isNull();
        service.start(student,id);expire(id);
        assertThat(service.autoSubmit(id,student)).isTrue();
        assertThat(service.studentDetail(student,id).result().score()).isEqualByComparingTo("0");
        assertThat(service.autoSubmit(id,student)).isFalse();
        assertThat(notifications.unreadCount(student)).isEqualTo(1);
    }
    @Test void timeoutAndLateManualSubmissionProduceOnlySavedAnswersOnce() throws Exception {
        UUID id=published(List.of(q("TRUE_FALSE",List.of("true"))));
        var view=service.start(student,id);
        service.saveDraft(student,id,new SaveDraft(0L,answers(view,List.of(List.of("false"))).answers()));
        expire(id);
        ExecutorService pool=Executors.newFixedThreadPool(3);CountDownLatch gate=new CountDownLatch(1);
        try {
            Callable<Boolean> auto=()->{gate.await();return service.autoSubmit(id,student);};
            var a=pool.submit(auto);var b=pool.submit(auto);
            var manual=pool.submit(()->{gate.await();try{service.submit(student,id,new Submit(1L,answers(view,List.of(List.of("true"))).answers()));return 200;}catch(ApiException e){return e.status().value();}});
            gate.countDown();
            assertThat(List.of(a.get(15,TimeUnit.SECONDS),b.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);
            assertThat(manual.get(15,TimeUnit.SECONDS)).isEqualTo(409);
            var result=service.studentDetail(student,id).result();
            assertThat(result.score()).isEqualByComparingTo("0");
            assertThat(result.answers().get(0).answer()).containsExactly("false");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM edu_exam_submission WHERE exam_id=?",Integer.class,id)).isEqualTo(1);
        } finally {pool.shutdownNow();}
    }
    @Test void failedAutoSubmitRollsBackAndDoesNotBlockOtherAttemptsThenRetries() {
        UUID bad=published(List.of(q("TRUE_FALSE",List.of("true"))));
        var view=service.start(student,bad);
        service.saveDraft(student,bad,new SaveDraft(0L,answers(view,List.of(List.of("true"))).answers()));expire(bad);
        UUID good=published(List.of(q("TRUE_FALSE",List.of("false"))));
        service.start(student,good);expire(good);
        var worker=new ExamAutoSubmitJob(new ExamWorkflowRepository(jdbc),service);
        jdbc.execute("ALTER TABLE edu_exam_answer ADD CONSTRAINT test_reject_auto CHECK (answer <> '[\"true\"]'::jsonb) NOT VALID");
        try {
            worker.runBatch();
            assertThat(service.studentDetail(student,bad).result()).isNull();
            assertThat(service.studentDetail(student,bad).draft().revision()).isEqualTo(1);
            assertThat(service.studentDetail(student,good).result()).isNotNull();
            assertThat(new ExamWorkflowRepository(jdbc).dueAttempts(100)).doesNotContain(new DueAttempt(bad,student));
        } finally {jdbc.execute("ALTER TABLE edu_exam_answer DROP CONSTRAINT test_reject_auto");}
        jdbc.update("UPDATE edu_exam_attempt SET auto_submit_retry_at=now()-interval '1 second' WHERE exam_id=?",bad);
        worker.runBatch();
        assertThat(service.studentDetail(student,bad).result().score()).isEqualByComparingTo("10");
    }
}
