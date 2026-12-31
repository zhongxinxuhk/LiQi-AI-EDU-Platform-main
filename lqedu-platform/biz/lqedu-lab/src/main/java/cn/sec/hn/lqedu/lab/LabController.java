package cn.sec.hn.lqedu.lab;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 实验教学域 REST API：实验模板、评测用例、启动实验（调度器对接）、提交、自动评测与成绩 [TD-7.1]。
 */
@RestController
@RequestMapping("/api/labs")
public class LabController {

    private final LabService labs;

    public LabController(LabService labs) {
        this.labs = labs;
    }

    @GetMapping("/templates")
    public List<LabRepository.LabTemplate> listTemplates(@RequestParam(required = false) Boolean enabledOnly) {
        return labs.listTemplates(enabledOnly);
    }

    @GetMapping("/templates/{id}")
    public Map<String, Object> getTemplate(@PathVariable UUID id) {
        return labs.getTemplateDetail(id);
    }

    @PostMapping("/templates")
    @ResponseStatus(HttpStatus.CREATED)
    public LabRepository.LabTemplate createTemplate(@RequestBody LabService.TemplateRequest request) {
        return labs.createTemplate(request);
    }

    @PutMapping("/templates/{id}")
    public LabRepository.LabTemplate updateTemplate(@PathVariable UUID id,
                                                    @RequestBody LabService.TemplateRequest request) {
        return labs.updateTemplate(id, request);
    }

    @DeleteMapping("/templates/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTemplate(@PathVariable UUID id) {
        labs.deleteTemplate(id);
    }

    @GetMapping("/templates/{id}/cases")
    public List<LabRepository.LabTestCase> listCases(@PathVariable UUID id) {
        return labs.listCases(id);
    }

    @PostMapping("/templates/{id}/cases")
    @ResponseStatus(HttpStatus.CREATED)
    public LabRepository.LabTestCase addCase(@PathVariable UUID id,
                                             @RequestBody LabService.TestCaseRequest request) {
        return labs.addCase(id, request);
    }

    @DeleteMapping("/templates/{id}/cases/{caseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteCase(@PathVariable UUID id, @PathVariable UUID caseId) {
        labs.deleteCase(id, caseId);
    }

    @PostMapping("/templates/{id}/start")
    public ResponseEntity<Map<String, Object>> startLab(@PathVariable UUID id,
                                                        @RequestBody LabService.StartLabRequest request) {
        return ResponseEntity.accepted().body(labs.startLab(id, request));
    }

    @GetMapping("/submissions")
    public List<LabRepository.LabSubmission> listSubmissions(
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) UUID templateId,
            @RequestParam(defaultValue = "50") int limit) {
        return labs.listSubmissions(userId, templateId, limit);
    }

    @GetMapping("/submissions/{id}")
    public LabRepository.LabSubmission getSubmission(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "false") boolean syncJob) {
        return labs.getSubmission(id, syncJob);
    }

    @PostMapping("/submissions/{id}/submit")
    public LabRepository.LabSubmission submit(@PathVariable UUID id,
                                              @RequestBody LabService.SubmitLabRequest request) {
        return labs.submit(id, request);
    }

    @PostMapping("/submissions/{id}/evaluate")
    public LabService.EvaluationResponse evaluate(@PathVariable UUID id) {
        return labs.evaluate(id);
    }

    @PutMapping("/submissions/{id}/grade")
    public LabRepository.LabSubmission manualGrade(@PathVariable UUID id,
                                                   @RequestBody LabService.ManualGradeRequest request) {
        return labs.manualGrade(id, request);
    }

    @PostMapping("/submissions/batch-grade")
    public Map<String, Object> batchGrade(@RequestBody LabService.BatchGradeRequest request) {
        return labs.batchGrade(request);
    }

    @GetMapping("/templates/{id}/leaderboard")
    public List<LabService.LeaderboardEntry> leaderboard(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "20") int limit) {
        return labs.templateLeaderboard(id, limit);
    }

    @GetMapping("/grades")
    public List<Map<String, Object>> listGrades(
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) UUID templateId) {
        return labs.listGrades(userId, templateId);
    }
}
