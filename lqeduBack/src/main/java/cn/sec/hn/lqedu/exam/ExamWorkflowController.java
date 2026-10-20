package cn.sec.hn.lqedu.exam;

import cn.sec.hn.lqedu.auth.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;
import static cn.sec.hn.lqedu.exam.ExamWorkflowDto.*;

@RestController
@RequestMapping("/api/admin")
public class ExamWorkflowController {
    private final ExamWorkflowService service;
    public ExamWorkflowController(ExamWorkflowService service) { this.service=service; }
    @GetMapping("/teacher-exams") @RequireAnyRole("teacher")
    public List<Paper> list(@ActorUserId UUID teacher,@RequestParam(defaultValue="1") int page,
                           @RequestParam(defaultValue="20") int pageSize) { return service.teacherList(teacher,page,pageSize); }
    @PostMapping("/teacher-exams") @RequireAnyRole("teacher") @ResponseStatus(HttpStatus.CREATED)
    public TeacherView create(@ActorUserId UUID teacher,@RequestBody Create body) { return service.create(teacher,body); }
    @GetMapping("/teacher-exams/{examId}") @RequireAnyRole("teacher")
    public TeacherView teacherDetail(@ActorUserId UUID teacher,@PathVariable UUID examId) { return service.teacherDetail(teacher,examId); }
    @PostMapping("/teacher-exams/{examId}/publish") @RequireAnyRole("teacher")
    public TeacherView publish(@ActorUserId UUID teacher,@PathVariable UUID examId) { return service.publish(teacher,examId); }
    @GetMapping("/teacher-exams/{examId}/submissions/{studentId}") @RequireAnyRole("teacher")
    public ReviewView reviewDetail(@ActorUserId UUID teacher,@PathVariable UUID examId,@PathVariable UUID studentId) {
        return service.reviewDetail(teacher,examId,studentId);
    }
    @PostMapping("/teacher-exams/{examId}/submissions/{studentId}/review") @RequireAnyRole("teacher")
    public ReviewView review(@ActorUserId UUID teacher,@PathVariable UUID examId,@PathVariable UUID studentId,@RequestBody Review body) {
        return service.review(teacher,examId,studentId,body);
    }
    @GetMapping("/students/{studentId}/exams/{examId}") @RequireSelfOrAdmin("studentId")
    public StudentView detail(@PathVariable UUID studentId,@PathVariable UUID examId) { return service.studentDetail(studentId,examId); }
    @PostMapping("/students/{studentId}/exams/{examId}/start") @RequireSelfOrAdmin("studentId")
    public StudentView start(@PathVariable UUID studentId,@PathVariable UUID examId) { return service.start(studentId,examId); }
    @PostMapping("/students/{studentId}/exams/{examId}/submissions") @RequireSelfOrAdmin("studentId")
    public StudentView submit(@PathVariable UUID studentId,@PathVariable UUID examId,@RequestBody Submit body) { return service.submit(studentId,examId,body); }
    @PutMapping("/students/{studentId}/exams/{examId}/draft") @RequireSelfOrAdmin("studentId")
    public Draft saveDraft(@PathVariable UUID studentId,@PathVariable UUID examId,@RequestBody SaveDraft body) {
        return service.saveDraft(studentId,examId,body);
    }
}
