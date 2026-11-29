package cn.sec.hn.lqedu.exam;

import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.*;
import cn.sec.hn.lqedu.notification.NotificationService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.*;
import static cn.sec.hn.lqedu.exam.ExamWorkflowDto.*;

@Service
public class ExamWorkflowService {
    private final ExamWorkflowRepository repository;
    private final CourseRepository courses;
    private final IamRepository users;
    private final NotificationService notifications;
    private static final Set<String> TYPES=Set.of("SINGLE_CHOICE","MULTIPLE_CHOICE","TRUE_FALSE","FILL_BLANK","PROGRAMMING","SUBJECTIVE");
    public ExamWorkflowService(ExamWorkflowRepository repository, CourseRepository courses, IamRepository users,
                               NotificationService notifications) {
        this.repository=repository; this.courses=courses; this.users=users;
        this.notifications=notifications;
    }
    public List<Paper> teacherList(UUID teacher,int page,int size) {
        role(teacher,AuthRole.teacher);
        int limit=Math.max(1,Math.min(size,100));
        return repository.teacherList(teacher,limit,((long)Math.max(1,page)-1)*limit);
    }
    @Transactional
    public TeacherView create(UUID teacher,Create request) {
        role(teacher,AuthRole.teacher);
        validate(request);
        ownCourse(teacher,request.courseId());
        UUID id=UUID.randomUUID();
        BigDecimal total=request.questions().stream().map(QuestionInput::score).reduce(BigDecimal.ZERO,BigDecimal::add);
        repository.create(id,teacher,request,total);
        return teacherDetail(teacher,id);
    }
    public TeacherView teacherDetail(UUID teacher,UUID id) {
        Paper paper=teacherPaper(teacher,id,false);
        return new TeacherView(paper,repository.questions(id),repository.submissions(id));
    }
    @Transactional
    public TeacherView publish(UUID teacher,UUID id) {
        Paper p=teacherPaper(teacher,id,true);
        if(!"DRAFT".equals(p.status())) conflict("考试已发布，不能重复发布或修改试卷。");
        if(p.endAt()==null || !repository.now().isBefore(p.endAt())) bad("考试结束时间必须晚于当前时间。");
        if(repository.questions(id).isEmpty()) bad("试卷至少需要一道题。");
        repository.publish(id);
        return teacherDetail(teacher,id);
    }
    @Transactional(readOnly=true)
    public StudentView studentDetail(UUID student,UUID id) {
        Paper p=studentPaper(student,id,false);
        Attempt a=repository.attempt(id,student);
        Result result=repository.result(id,student);
        OffsetDateTime now=repository.now();
        // 未开考、未开始作答、超时且未交卷的用户均不能通过 GET 获取试题。
        boolean reveal=result!=null || (a!=null && "PUBLISHED".equals(p.status()) && now.isBefore(a.deadlineAt()));
        List<Question> questions=reveal?repository.questions(id).stream()
                .map(q->new Question(q.id(),q.type(),q.stem(),q.options(),q.score())).toList():List.of();
        return new StudentView(p,a,now,questions,result,a==null || result!=null?null:repository.draft(id,student));
    }
    @Transactional
    public StudentView start(UUID student,UUID id) {
        Paper p=studentPaper(student,id,true);
        if(repository.result(id,student)!=null) conflict("已经交卷，不能重考。");
        OffsetDateTime now=repository.now();
        window(p,now);
        Attempt existing=repository.attempt(id,student);
        if(existing!=null && !now.isBefore(existing.deadlineAt())) conflict("作答时间已结束，不能重新计时。");
        OffsetDateTime deadline=now.plusMinutes(p.durationMinutes());
        if(deadline.isAfter(p.endAt())) deadline=p.endAt();
        repository.start(id,student,now,deadline);
        return studentDetail(student,id);
    }
    @Transactional
    public Draft saveDraft(UUID student,UUID id,SaveDraft request) {
        Paper p=studentPaper(student,id,true);
        activeAttempt(student,id,p);
        if(request==null) bad("答案格式不正确。");
        checkRevision(request.revision(),repository.draft(id,student));
        List<TeacherQuestion> questions=repository.questions(id);
        Map<UUID,List<String>> answers=validatedAnswers(request.answers(),questions);
        repository.saveDraft(id,student,request.revision(),questions.stream().filter(q->answers.containsKey(q.id()))
                .map(q->new AnswerInput(q.id(),answers.get(q.id()))).toList());
        return repository.draft(id,student);
    }
    private Attempt activeAttempt(UUID student,UUID id,Paper p) {
        if(repository.result(id,student)!=null) conflict("已经交卷，请查看结果。");
        OffsetDateTime now=repository.now();
        window(p,now);
        Attempt attempt=repository.attempt(id,student);
        if(attempt==null) conflict("请先开始考试。");
        if(!now.isBefore(attempt.deadlineAt())) conflict("作答时间已结束，服务端将按已保存答案收卷。");
        return attempt;
    }
    private static void checkRevision(Long revision,Draft draft) {
        if(revision==null || revision<0) bad("请提供有效的答案版本。");
        if(draft==null || revision!=draft.revision()) conflict("答案版本已变化，请重新读取已保存答案，避免覆盖其他页面的作答。");
    }
    @Transactional
    public StudentView submit(UUID student,UUID id,Submit request) {
        // 与开始/发布共用考试行锁，确保并发交卷只能有一个成功且状态变化原子化。
        Paper p=studentPaper(student,id,true);
        activeAttempt(student,id,p);
        if(request==null) bad("答案格式不正确。");
        checkRevision(request.revision(),repository.draft(id,student));
        List<TeacherQuestion> questions=repository.questions(id);
        Map<UUID,List<String>> answers=validatedAnswers(request.answers(),questions);
        gradeAndSubmit(student,p,questions,answers,repository.now(),"MANUAL");
        return studentDetail(student,id);
    }
    /** 由后台扫描调用，每份答卷独立事务；账号或班级后续变化不应丢弃已开始的考试。 */
    @Transactional
    public boolean autoSubmit(UUID id,UUID student) {
        Paper paper=find(id,true);
        if(repository.result(id,student)!=null) return false;
        Attempt attempt=repository.attempt(id,student);
        if(attempt==null || !attempt.autoSubmitEnabled() || repository.now().isBefore(attempt.deadlineAt())) return false;
        List<TeacherQuestion> questions=repository.questions(id);
        var answers=validatedAnswers(repository.draft(id,student).answers(),questions);
        gradeAndSubmit(student,paper,questions,answers,attempt.deadlineAt(),"TIMEOUT");
        return true;
    }
    private static Map<UUID,List<String>> validatedAnswers(List<AnswerInput> input,List<TeacherQuestion> questions) {
        if(input==null || input.size()>100) bad("答案格式不正确。");
        Set<UUID> questionIds=new HashSet<>(questions.stream().map(TeacherQuestion::id).toList());
        Map<UUID,List<String>> answers=new HashMap<>();
        for(AnswerInput a:input) {
            if(a==null || !questionIds.contains(a.questionId()) || answers.containsKey(a.questionId())) bad("答案包含未知或重复题目。");
            validateStrings(a.answer(),20,10000);
            // 草稿与人工题保留原始缩进、空格和换行；只在客观判分时规范化。
            answers.put(a.questionId(),a.answer()==null?List.of():List.copyOf(a.answer()));
        }
        for(var q:questions) validateAnswer(q.type(),q.options(),answers.getOrDefault(q.id(),List.of()),false);
        return answers;
    }
    private void gradeAndSubmit(UUID student,Paper paper,List<TeacherQuestion> questions,Map<UUID,List<String>> answers,
                                OffsetDateTime submittedAt,String source) {
        BigDecimal total=BigDecimal.ZERO;
        boolean pending=false;
        List<AnswerResult> results=new ArrayList<>();
        for(TeacherQuestion q:questions) {
            List<String> answer=answers.getOrDefault(q.id(),List.of());
            validateAnswer(q.type(),q.options(),answer,false);
            BigDecimal score;
            if(Set.of("PROGRAMMING","SUBJECTIVE").contains(q.type())) { score=null;pending=true; }
            else {
                List<String> reference=validateStrings(q.referenceAnswer(),20,10000);
                List<String> normalized=validateStrings(answer,20,10000);
                boolean correct="MULTIPLE_CHOICE".equals(q.type())
                        ? new HashSet<>(normalized).equals(new HashSet<>(reference)) : normalized.equals(reference);
                score=correct?q.score():BigDecimal.ZERO;
                total=total.add(score);
            }
            results.add(new AnswerResult(q.id(),answer,score));
        }
        UUID submissionId=UUID.randomUUID();
        repository.submit(submissionId,paper.id(),student,pending?"PENDING_REVIEW":"AUTO_GRADED",pending?null:total,submittedAt,results,source);
        if (!pending) notifications.notifyExamResult(submissionId,student,paper.id(),paper.title());
    }
    @Transactional(readOnly=true)
    public ReviewView reviewDetail(UUID teacher, UUID id, UUID student) {
        Paper paper=teacherPaper(teacher,id,false);
        Result result=repository.result(id,student);
        if(result==null) throw new ApiException(HttpStatus.NOT_FOUND,"学生交卷不存在。");
        return new ReviewView(paper,student,repository.questions(id),result);
    }
    @Transactional
    public ReviewView review(UUID teacher, UUID id, UUID student, Review request) {
        Paper paper=teacherPaper(teacher,id,true);
        Result result=repository.result(id,student);
        if(result==null) throw new ApiException(HttpStatus.NOT_FOUND,"学生交卷不存在。");
        if(!"PENDING_REVIEW".equals(result.status())) conflict("试卷已评分，不能重复提交评阅。");
        if(request==null || request.scores()==null || request.scores().isEmpty() || request.scores().size()>100) bad("请完整填写待评分题的分数。");
        Map<UUID,TeacherQuestion> manual=new HashMap<>();
        for(var q:repository.questions(id)) if(Set.of("SUBJECTIVE","PROGRAMMING").contains(q.type())) manual.put(q.id(),q);
        Set<UUID> seen=new HashSet<>();
        BigDecimal total=BigDecimal.ZERO;
        for(var item:request.scores()) {
            if(item==null || !manual.containsKey(item.questionId()) || !seen.add(item.questionId())) bad("评阅包含未知、客观或重复题目。");
            if(item.score()==null || item.score().signum()<0 || item.score().scale()>2 || item.score().compareTo(manual.get(item.questionId()).score())>0) bad("分数必须在零与该题满分之间，最多两位小数。");
            total=total.add(item.score());
        }
        if(!seen.equals(manual.keySet())) bad("请完整填写全部待评分题。");
        for(var answer:result.answers()) if(!manual.containsKey(answer.questionId())) {
            if(answer.score()==null) conflict("客观题成绩异常，请联系管理员。");
            total=total.add(answer.score());
        }
        repository.review(result.id(),teacher,request.scores(),total);
        notifications.notifyExamResult(result.id(),student,paper.id(),paper.title());
        return reviewDetail(teacher,id,student);
    }
    private Paper teacherPaper(UUID teacher,UUID id,boolean lock) {
        role(teacher,AuthRole.teacher);
        Paper p=find(id,lock);
        if(!teacher.equals(p.createdBy())) throw new ApiException(HttpStatus.NOT_FOUND,"考试不存在。");
        ownCourse(teacher,p.courseId());return p;
    }
    private Paper studentPaper(UUID student,UUID id,boolean lock) {
        role(student,AuthRole.student);
        Paper p=find(id,lock);
        if(!repository.visible(id,student)) throw new ApiException(HttpStatus.NOT_FOUND,"考试不存在或不在你的课程内。");
        return p;
    }
    private Paper find(UUID id,boolean lock) {
        return repository.find(id,lock).orElseThrow(()->new ApiException(HttpStatus.NOT_FOUND,"考试不存在。"));
    }
    private void role(UUID id,AuthRole role) {
        if(id==null || !users.findRoles(id).contains(role)) throw new ApiException(HttpStatus.FORBIDDEN,"当前账号不具备所需角色。");
    }
    private void ownCourse(UUID teacher,UUID course) {
        if(!courses.teacherOwnsCourse(course,teacher)) throw new ApiException(HttpStatus.FORBIDDEN,"只能管理本人课程的考试。");
    }
    private static void window(Paper p,OffsetDateTime now) {
        if(!"PUBLISHED".equals(p.status()) || p.startAt()==null || p.endAt()==null
                || now.isBefore(p.startAt()) || !now.isBefore(p.endAt())) conflict("考试尚未开始或已经结束。");
    }
    static void validate(Create r) {
        if(r==null || r.courseId()==null || r.title()==null || r.title().isBlank() || r.title().strip().length()>200) bad("课程与考试标题必填，标题最多 200 字符。");
        if(r.description()!=null && r.description().length()>5000) bad("考试说明最多 5000 字符。");
        if(r.startAt()==null || r.endAt()==null || !r.endAt().isAfter(r.startAt()) || r.durationMinutes()<1 || r.durationMinutes()>480) bad("请设置有效时间窗，考试时长为 1—480 分钟。");
        if(r.questions()==null || r.questions().isEmpty() || r.questions().size()>100) bad("试卷需要 1—100 道题。");
        BigDecimal total=BigDecimal.ZERO;
        for(var q:r.questions()) {
            if(q==null || q.type()==null || !TYPES.contains(q.type()) || q.stem()==null || q.stem().isBlank() || q.stem().length()>10000) bad("题型或题干不正确。");
            if(q.score()==null || q.score().signum()<=0 || q.score().scale()>2 || q.score().compareTo(new BigDecimal("9999.99"))>0) bad("题目分值须为正数且最多两位小数。");
            total=total.add(q.score());
            List<String> options=validateStrings(q.options(),20,2000);
            if(options.stream().anyMatch(String::isBlank) || new HashSet<>(options).size()!=options.size()) bad("选项不能重复或为空。");
            boolean choice=q.type().endsWith("CHOICE");
            if(choice && options.size()<2) bad("选择题至少需要两个选项。");
            if(!choice && !options.isEmpty()) bad("只有选择题可以设置选项。");
            List<String> reference=validateStrings(q.referenceAnswer(),20,10000);
            validateAnswer(q.type(),options,reference,true);
        }
        if(total.compareTo(new BigDecimal("9999.99"))>0) bad("总分不能超过 9999.99。");
    }
    private static List<String> validateStrings(List<String> values,int size,int length) {
        if(values==null) return List.of();
        if(values.size()>size || values.stream().anyMatch(s->s==null || s.length()>length)) bad("答案或选项超过长度限制。");
        return values.stream().map(String::strip).toList();
    }
    private static void validateAnswer(String type,List<String> options,List<String> answer,boolean reference) {
        boolean manual=Set.of("PROGRAMMING","SUBJECTIVE").contains(type);
        if(reference && !manual && (answer.isEmpty() || answer.stream().anyMatch(String::isBlank))) bad("客观题必须填写参考答案。");
        if(Set.of("SINGLE_CHOICE","TRUE_FALSE","PROGRAMMING","SUBJECTIVE").contains(type) && answer.size()>1) bad("该题型只允许一个答案。");
        if(type.endsWith("CHOICE") && (new HashSet<>(answer).size()!=answer.size()
                || answer.stream().anyMatch(a->!a.matches("[0-9]+") || a.length()>2 || Integer.parseInt(a)>=options.size()))) bad("选择题答案必须是有效且不重复的选项序号。");
        if("TRUE_FALSE".equals(type) && answer.stream().anyMatch(a->!Set.of("true","false").contains(a))) bad("判断题答案须为 true 或 false。");
    }
    private static void bad(String message) { throw new ApiException(HttpStatus.BAD_REQUEST,message); }
    private static void conflict(String message) { throw new ApiException(HttpStatus.CONFLICT,message); }
}
