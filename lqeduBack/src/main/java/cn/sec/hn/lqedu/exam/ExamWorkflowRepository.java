package cn.sec.hn.lqedu.exam;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import cn.sec.hn.lqedu.iam.ApiException;
import org.springframework.http.HttpStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.*;
import static cn.sec.hn.lqedu.exam.ExamWorkflowDto.*;

@Repository
public class ExamWorkflowRepository {
    private final JdbcTemplate jdbc;
    private static final ObjectMapper JSON = new ObjectMapper();
    public ExamWorkflowRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public OffsetDateTime now() { return jdbc.queryForObject("SELECT clock_timestamp()", OffsetDateTime.class); }
    public List<Paper> teacherList(UUID teacher, int limit, long offset) {
        return jdbc.query("SELECT * FROM edu_exam WHERE created_by=? ORDER BY created_at DESC, id LIMIT ? OFFSET ?",
                this::paper, teacher, limit, offset);
    }
    public Optional<Paper> find(UUID id, boolean lock) {
        return jdbc.query("SELECT * FROM edu_exam WHERE id=?" + (lock ? " FOR UPDATE" : ""), this::paper, id).stream().findFirst();
    }
    public boolean visible(UUID exam, UUID student) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM edu_exam e JOIN edu_course_class cc ON cc.course_id=e.course_id
              JOIN edu_class_student cs ON cs.class_id=cc.class_id
              WHERE e.id=? AND e.status IN ('PUBLISHED','CLOSED') AND cc.status='ACTIVE'
              AND cs.student_id=? AND cs.status='ACTIVE')
            """, Boolean.class, exam, student));
    }
    public void create(UUID id, UUID teacher, Create request, java.math.BigDecimal total) {
        jdbc.update("""
            INSERT INTO edu_exam(id,course_id,title,description,start_at,end_at,duration_minutes,total_score,created_by)
            VALUES (?,?,?,?,?,?,?,?,?)
            """, id, request.courseId(), request.title().strip(), request.description(), request.startAt(),
                request.endAt(), request.durationMinutes(), total, teacher);
        int order=0;
        for (QuestionInput q : request.questions()) {
            jdbc.update("""
                INSERT INTO edu_exam_question(id,exam_id,question_type,stem,options,reference_answer,score,sort_order)
                VALUES (?,?,?,?,?::jsonb,?::jsonb,?,?)
                """, UUID.randomUUID(), id, q.type(), q.stem().strip(), json(q.options()), json(q.referenceAnswer()), q.score(), order++);
        }
    }
    public void publish(UUID id) {
        jdbc.update("UPDATE edu_exam SET status='PUBLISHED',updated_at=clock_timestamp() WHERE id=? AND status='DRAFT'", id);
    }
    public List<TeacherQuestion> questions(UUID exam) {
        return jdbc.query("SELECT * FROM edu_exam_question WHERE exam_id=? ORDER BY sort_order,id", (rs,n) ->
            new TeacherQuestion(rs.getObject("id",UUID.class),rs.getString("question_type"),rs.getString("stem"),
                array(rs.getString("options")),rs.getBigDecimal("score"),array(rs.getString("reference_answer"))), exam);
    }
    public Attempt attempt(UUID exam, UUID student) {
        return jdbc.query("SELECT started_at,deadline_at,auto_submit_enabled FROM edu_exam_attempt WHERE exam_id=? AND student_id=?",
                (rs,n) -> new Attempt(rs.getObject(1,OffsetDateTime.class),rs.getObject(2,OffsetDateTime.class),rs.getBoolean(3)), exam,student)
                .stream().findFirst().orElse(null);
    }
    public void start(UUID exam, UUID student, OffsetDateTime now, OffsetDateTime deadline) {
        jdbc.update("INSERT INTO edu_exam_attempt(exam_id,student_id,started_at,deadline_at) VALUES(?,?,?,?) ON CONFLICT DO NOTHING",
                exam,student,now,deadline);
    }
    public Draft draft(UUID exam, UUID student) {
        return jdbc.query("SELECT draft_revision,draft_saved_at,draft_answers FROM edu_exam_attempt WHERE exam_id=? AND student_id=?",
                (rs,n) -> new Draft(rs.getLong(1),rs.getObject(2,OffsetDateTime.class),draftAnswers(rs.getString(3))),exam,student)
                .stream().findFirst().orElse(null);
    }
    public void saveDraft(UUID exam, UUID student, long revision, List<AnswerInput> answers) {
        int changed=jdbc.update("""
            UPDATE edu_exam_attempt SET draft_answers=?::jsonb,draft_revision=draft_revision+1,draft_saved_at=clock_timestamp(),auto_submit_enabled=TRUE
            WHERE exam_id=? AND student_id=? AND draft_revision=? AND deadline_at>clock_timestamp()
            """,json(answers),exam,student,revision);
        if(changed!=1) throw new ApiException(HttpStatus.CONFLICT,"答案版本已变化或已到截止时间，请读取最新状态。");
    }
    public List<DueAttempt> dueAttempts(int limit) {
        return jdbc.query("""
            SELECT a.exam_id,a.student_id FROM edu_exam_attempt a
            WHERE a.completed_at IS NULL AND a.auto_submit_enabled AND a.deadline_at<=statement_timestamp()
              AND (a.auto_submit_retry_at IS NULL OR a.auto_submit_retry_at<=statement_timestamp())
              AND NOT EXISTS(SELECT 1 FROM edu_exam_submission s WHERE s.exam_id=a.exam_id AND s.student_id=a.student_id)
            ORDER BY a.deadline_at,a.exam_id,a.student_id LIMIT ?
            """,(rs,n)->new DueAttempt(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class)),limit);
    }
    public void deferAutoSubmit(DueAttempt attempt) {
        jdbc.update("UPDATE edu_exam_attempt SET auto_submit_retry_at=clock_timestamp()+interval '1 minute' WHERE exam_id=? AND student_id=?",
                attempt.examId(),attempt.studentId());
    }
    public Result result(UUID exam, UUID student) {
        var rows=jdbc.query("SELECT * FROM edu_exam_submission WHERE exam_id=? AND student_id=?", (rs,n) ->
            new Result(rs.getObject("id",UUID.class),rs.getString("status"),rs.getBigDecimal("score"),
                    rs.getObject("submitted_at",OffsetDateTime.class),List.of(),rs.getString("submission_source")), exam,student);
        if(rows.isEmpty()) return null;
        Result r=rows.get(0);
        var answers=jdbc.query("""
            SELECT a.* FROM edu_exam_answer a JOIN edu_exam_question q ON q.id=a.question_id
            WHERE a.submission_id=? ORDER BY q.sort_order,q.id
            """, (rs,n) -> new AnswerResult(rs.getObject("question_id",UUID.class),array(rs.getString("answer")),rs.getBigDecimal("score")),r.id());
        return new Result(r.id(),r.status(),r.score(),r.submittedAt(),answers,r.submissionSource());
    }
    public void submit(UUID id, UUID exam, UUID student, String status, java.math.BigDecimal total,
                       OffsetDateTime now, List<AnswerResult> answers, String source) {
        int inserted=jdbc.update("""
            INSERT INTO edu_exam_submission(id,exam_id,student_id,status,score,submitted_at,graded_at,submission_source)
            SELECT ?,?,?,?,?,?,CASE WHEN ? THEN clock_timestamp() ELSE NULL END,?
            FROM edu_exam_attempt WHERE exam_id=? AND student_id=? AND (?='TIMEOUT' OR deadline_at>clock_timestamp())
            """,id,exam,student,status,total,now,total!=null,source,exam,student,source);
        if(inserted!=1) throw new ApiException(HttpStatus.CONFLICT,"作答时间已结束，服务端将按已保存答案收卷。");
        for(var a:answers) jdbc.update("""
            INSERT INTO edu_exam_answer(id,submission_id,question_id,answer,is_correct,score,graded_at)
            VALUES(?,?,?,?::jsonb,?,?,CASE WHEN ? THEN clock_timestamp() ELSE NULL END)
            """,UUID.randomUUID(),id,a.questionId(),json(a.answer()),a.score()==null?null:a.score().signum()>0,a.score(),a.score()!=null);
        jdbc.update("UPDATE edu_exam_attempt SET completed_at=clock_timestamp() WHERE exam_id=? AND student_id=?",exam,student);
    }
    public void review(UUID submission, UUID teacher, List<ReviewScore> scores, java.math.BigDecimal total) {
        for (var item : scores) {
            int changed = jdbc.update("UPDATE edu_exam_answer SET score=?,graded_by=?,graded_at=clock_timestamp() WHERE submission_id=? AND question_id=? AND score IS NULL",
                    item.score(),teacher,submission,item.questionId());
            if (changed != 1) throw new IllegalStateException("Exam answer changed during review");
        }
        int changed = jdbc.update("UPDATE edu_exam_submission SET status='GRADED',score=?,graded_by=?,graded_at=clock_timestamp() WHERE id=? AND status='PENDING_REVIEW'",
                total,teacher,submission);
        if (changed != 1) throw new IllegalStateException("Exam submission changed during review");
    }
    public List<SubmissionSummary> submissions(UUID exam) {
        return jdbc.query("""
            SELECT s.*,COALESCE(u.display_name_zh,u.username) AS name FROM edu_exam_submission s JOIN app_user u ON u.id=s.student_id
            WHERE s.exam_id=? ORDER BY s.submitted_at,s.id
            """,(rs,n)->new SubmissionSummary(rs.getObject("student_id",UUID.class),rs.getString("name"),
                rs.getString("status"),rs.getBigDecimal("score"),rs.getObject("submitted_at",OffsetDateTime.class)),exam);
    }
    private Paper paper(ResultSet rs,int n) throws SQLException {
        return new Paper(rs.getObject("id",UUID.class),rs.getObject("course_id",UUID.class),rs.getString("title"),
            rs.getString("description"),rs.getString("status"),rs.getObject("start_at",OffsetDateTime.class),
            rs.getObject("end_at",OffsetDateTime.class),rs.getInt("duration_minutes"),rs.getBigDecimal("total_score"),rs.getObject("created_by",UUID.class));
    }
    private static String json(Object value) {
        try { return JSON.writeValueAsString(value==null?List.of():value); }
        catch(Exception e) { throw new IllegalArgumentException("Invalid exam JSON",e); }
    }
    private static List<String> array(String value) {
        if(value==null || "null".equals(value)) return List.of();
        try { return JSON.readValue(value,new TypeReference<List<String>>(){}); }
        catch(Exception e) { throw new IllegalStateException("Invalid stored exam JSON",e); }
    }
    private static List<AnswerInput> draftAnswers(String value) {
        try { return JSON.readValue(value,new TypeReference<List<AnswerInput>>(){}); }
        catch(Exception e) { throw new IllegalStateException("Invalid stored exam draft",e); }
    }
}
