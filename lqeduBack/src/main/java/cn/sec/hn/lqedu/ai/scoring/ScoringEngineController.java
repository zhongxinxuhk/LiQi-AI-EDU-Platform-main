package cn.sec.hn.lqedu.ai.scoring;

import cn.sec.hn.lqedu.auth.RequireSelfOrAdmin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin")
public class ScoringEngineController {
    private final ScoringEngineService service;

    public ScoringEngineController(ScoringEngineService service) {
        this.service = service;
    }

    @PostMapping("/teachers/{teacherId}/submissions/{submissionId}/score-job")
    @RequireSelfOrAdmin("teacherId")
    public ScoringJobRecord enqueue(
            @PathVariable UUID teacherId, @PathVariable UUID submissionId) {
        return service.enqueue(teacherId, submissionId);
    }

    @GetMapping("/teachers/{teacherId}/submissions/{submissionId}/score-jobs")
    @RequireSelfOrAdmin("teacherId")
    public List<ScoringJobRecord> listJobs(
            @PathVariable UUID teacherId, @PathVariable UUID submissionId) {
        return service.listJobs(teacherId, submissionId);
    }

    @GetMapping("/teachers/{teacherId}/score-jobs/{jobId}")
    @RequireSelfOrAdmin("teacherId")
    public ScoringJobRecord getJob(
            @PathVariable UUID teacherId, @PathVariable UUID jobId) {
        return service.getJob(teacherId, jobId);
    }
}
