package cn.sec.hn.lqedu.grading;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin")
public class GradingController {
    private final GradingService service;

    public GradingController(GradingService service) {
        this.service = service;
    }

    @PostMapping("/teachers/{teacherId}/submissions/{submissionId}/grade")
    public GradingResponse manualGrade(
            @PathVariable UUID teacherId,
            @PathVariable UUID submissionId,
            @RequestBody GradeSubmissionRequest request
    ) {
        return service.manualGrade(teacherId, submissionId, request);
    }

    @PostMapping("/teachers/{teacherId}/assignments/{assignmentId}/auto-grade")
    public List<GradingResponse> autoGradeAssignment(
            @PathVariable UUID teacherId, @PathVariable UUID assignmentId) {
        return service.autoGradeAssignment(teacherId, assignmentId);
    }
}