package cn.sec.hn.lqedu.exam;

import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.*;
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
    UUID teacher,student,course;
    @BeforeAll static void database() throws Exception {
        pg=EmbeddedPostgres.builder().setPort(0).setLocaleConfig("locale","C").start();
        var ds=pg.getPostgresDatabase();jdbc=new JdbcTemplate(ds);
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").load().migrate();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM edu_exam_attempt",Integer.class)).isZero();
        var target=new ExamWorkflowService(new ExamWorkflowRepository(jdbc),new CourseRepository(jdbc),new IamRepository(jdbc));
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
        var graded=service.review(teacher,id,student,body).result();
        assertThat(graded.status()).isEqualTo("GRADED");assertThat(graded.score()).isEqualByComparingTo("16.25");
        assertThat(graded.answers().get(0).score()).isEqualByComparingTo("10");
        assertThat(service.studentDetail(student,id).result().score()).isEqualByComparingTo("16.25");
        assertThat(jdbc.queryForObject("SELECT graded_by FROM edu_exam_submission WHERE id=?",UUID.class,graded.id())).isEqualTo(teacher);
        status(()->service.review(teacher,id,student,body),HttpStatus.CONFLICT);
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
    }
    @Test void invalidPaperRejectedBeforeWriting() {
        status(()->service.create(teacher,input(List.of(q("TRUE_FALSE",List.of("yes"))))),HttpStatus.BAD_REQUEST);
        status(()->service.create(teacher,input(List.of(q("SINGLE_CHOICE",List.of("3"))))),HttpStatus.BAD_REQUEST);
        status(()->service.create(teacher,input(List.of())),HttpStatus.BAD_REQUEST);
        assertThat(service.teacherList(teacher,1,20)).isEmpty();
    }
}
