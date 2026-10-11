package cn.sec.hn.lqedu.assignment;

import cn.sec.hn.lqedu.auth.RequireSelfOrAdmin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin")
public class AssignmentController {
    private final AssignmentService service;

    public AssignmentController(AssignmentService service) {
        this.service = service;
    }

    /* ── 教师维度 ── */

    @GetMapping("/teachers/{teacherId}/assignments")
    @RequireSelfOrAdmin("teacherId")
    public AssignmentPageResponse teacherListAssignments(
            @PathVariable UUID teacherId,
            @RequestParam(required = false) UUID courseId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize
    ) {
        return service.teacherListAssignments(teacherId, courseId, status, page, pageSize);
    }

    @PostMapping("/teachers/{teacherId}/assignments")
    @RequireSelfOrAdmin("teacherId")
    public AssignmentResponse teacherCreateAssignment(
            @PathVariable UUID teacherId, @RequestBody AssignmentUpsertRequest request) {
        return service.teacherCreateAssignment(teacherId, request);
    }

    @PostMapping("/teachers/{teacherId}/assignments/{assignmentId}/publish")
    @RequireSelfOrAdmin("teacherId")
    public AssignmentResponse teacherPublishAssignment(
            @PathVariable UUID teacherId, @PathVariable UUID assignmentId) {
        return service.teacherPublishAssignment(teacherId, assignmentId);
    }

    @PostMapping("/teachers/{teacherId}/assignments/{assignmentId}/close")
    @RequireSelfOrAdmin("teacherId")
    public AssignmentResponse teacherCloseAssignment(
            @PathVariable UUID teacherId, @PathVariable UUID assignmentId) {
        return service.teacherCloseAssignment(teacherId, assignmentId);
    }

    @GetMapping("/teachers/{teacherId}/assignments/{assignmentId}/submissions")
    @RequireSelfOrAdmin("teacherId")
    public SubmissionPageResponse teacherListSubmissions(
            @PathVariable UUID teacherId,
            @PathVariable UUID assignmentId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize
    ) {
        return service.teacherListSubmissions(teacherId, assignmentId, page, pageSize);
    }

    /* ── 学生维度 ── */

    @GetMapping("/students/{studentId}/courses/{courseId}/assignments")
    @RequireSelfOrAdmin("studentId")
    public List<AssignmentResponse> studentListAssignments(
            @PathVariable UUID studentId, @PathVariable UUID courseId) {
        return service.studentListAssignments(studentId, courseId);
    }

    @PostMapping("/students/{studentId}/assignments/{assignmentId}/submissions")
    @RequireSelfOrAdmin("studentId")
    public SubmissionResponse studentSubmit(
            @PathVariable UUID studentId,
            @PathVariable UUID assignmentId,
            @RequestBody SubmissionUpsertRequest request
    ) {
        return service.studentSubmit(studentId, assignmentId, request);
    }

    @GetMapping("/students/{studentId}/assignments/{assignmentId}/submissions")
    @RequireSelfOrAdmin("studentId")
    public SubmissionResponse studentGetSubmission(
            @PathVariable UUID studentId, @PathVariable UUID assignmentId) {
        return service.studentGetSubmission(studentId, assignmentId);
    }
}
