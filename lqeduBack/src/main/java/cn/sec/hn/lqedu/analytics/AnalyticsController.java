package cn.sec.hn.lqedu.analytics;

import cn.sec.hn.lqedu.auth.RequireSelfOrAdmin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/admin")
public class AnalyticsController {
    private final AnalyticsService service;

    public AnalyticsController(AnalyticsService service) {
        this.service = service;
    }

    @GetMapping("/teachers/{teacherId}/courses/{courseId}/gradebook")
    @RequireSelfOrAdmin("teacherId")
    public GradebookResponse gradebook(
            @PathVariable UUID teacherId, @PathVariable UUID courseId) {
        return service.gradebook(teacherId, courseId);
    }

    @GetMapping("/teachers/{teacherId}/assignments/{assignmentId}/analytics")
    @RequireSelfOrAdmin("teacherId")
    public AssignmentAnalyticsResponse assignmentAnalytics(
            @PathVariable UUID teacherId, @PathVariable UUID assignmentId) {
        return service.assignmentAnalytics(teacherId, assignmentId);
    }

    @GetMapping("/teachers/{teacherId}/assignments/{assignmentId}/missing-students")
    @RequireSelfOrAdmin("teacherId")
    public MissingStudentResponse missingStudents(
            @PathVariable UUID teacherId, @PathVariable UUID assignmentId) {
        return service.missingStudents(teacherId, assignmentId);
    }

    @GetMapping("/students/{studentId}/courses/{courseId}/analytics")
    @RequireSelfOrAdmin("studentId")
    public StudentCourseAnalyticsResponse studentAnalytics(
            @PathVariable UUID studentId, @PathVariable UUID courseId) {
        return service.studentAnalytics(studentId, courseId);
    }
}
