package cn.sec.hn.lqedu.lab;

import cn.sec.hn.lqedu.common.cache.CacheKeyStandard;
import cn.sec.hn.lqedu.common.cache.LqeduRedisClient;
import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.common.mq.LqeduRabbitPublisher;
import cn.sec.hn.lqedu.common.mq.MqTopologyStandard;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 实验教学域业务编排：模板、评测用例、一键异步启停作业、提交、自动评测与成绩管理 [TD-7.1]。
 */
@Service
public class LabService {

    public record TemplateRequest(
            String code,
            String title,
            String courseCode,
            String version,
            String description,
            String imageId,
            Integer cpuCores,
            Integer memoryMb,
            Integer gpuCount,
            Integer ttlMinutes,
            String starterCode,
            Boolean enabled) {
    }

    public record TestCaseRequest(String name, String expectedKeyword, Integer weight, Integer sortOrder) {
    }

    public record StartLabRequest(UUID userId, UUID classId, Integer priority) {
    }

    public record SubmitLabRequest(String codeContent, String reportSummary) {
    }

    public record ManualGradeRequest(Integer score, String evaluator, String feedback) {
    }

    public record BatchGradeItem(UUID submissionId, Integer score, String feedback) {
    }

    public record BatchGradeRequest(String evaluator, List<BatchGradeItem> items) {
    }

    public record LeaderboardEntry(
            int rank,
            UUID userId,
            UUID submissionId,
            int score,
            int maxScore,
            double passRatio,
            Instant evaluatedAt) {
    }

    public record CaseResult(UUID caseId, String name, int weight, boolean passed) {
    }

    public record EvaluationResponse(
            LabRepository.LabSubmission submission,
            int score,
            int maxScore,
            List<CaseResult> cases) {
    }

    private final LabRepository repo;
    private final LabSchedulerClient scheduler;
    private final LabAuditClient audit;
    private final LabSandboxEvaluator sandboxEvaluator;
    private final LabAcademicClient academicClient;
    private final LqeduRedisClient redisClient;
    private final LqeduRabbitPublisher rabbitPublisher;

    public LabService(LabRepository repo, LabSchedulerClient scheduler, LabAuditClient audit) {
        this(repo, scheduler, audit, new LabSandboxEvaluator("SUBPROCESS", "docker", "python:3.12-alpine", "python3", 8L), null, null, null);
    }

    public LabService(
            LabRepository repo,
            LabSchedulerClient scheduler,
            LabAuditClient audit,
            LabSandboxEvaluator sandboxEvaluator,
            LabAcademicClient academicClient
    ) {
        this(repo, scheduler, audit, sandboxEvaluator, academicClient, null, null);
    }

    @Autowired
    public LabService(
            LabRepository repo,
            LabSchedulerClient scheduler,
            LabAuditClient audit,
            LabSandboxEvaluator sandboxEvaluator,
            LabAcademicClient academicClient,
            LqeduRedisClient redisClient,
            LqeduRabbitPublisher rabbitPublisher
    ) {
        this.repo = repo;
        this.scheduler = scheduler;
        this.audit = audit;
        this.sandboxEvaluator = sandboxEvaluator;
        this.academicClient = academicClient;
        this.redisClient = redisClient;
        this.rabbitPublisher = rabbitPublisher;
    }

    // ==================== 实验模板与用例 ====================

    public List<LabRepository.LabTemplate> listTemplates(Boolean enabledOnly) {
        return repo.listTemplates(enabledOnly);
    }

    public Map<String, Object> getTemplateDetail(UUID templateId) {
        LabRepository.LabTemplate template = requireTemplate(templateId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("template", template);
        out.put("cases", repo.listCases(templateId));
        return out;
    }

    @Transactional
    public LabRepository.LabTemplate createTemplate(TemplateRequest req) {
        if (req == null || isBlank(req.code()) || isBlank(req.title())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "实验模板编码与标题不能为空。");
        }
        String code = req.code().trim().toLowerCase(Locale.ROOT);
        if (repo.findTemplateByCode(code).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "实验模板编码已存在：" + code);
        }
        Instant now = Instant.now();
        LabRepository.LabTemplate template = new LabRepository.LabTemplate(
                UUID.randomUUID(),
                code,
                req.title().trim(),
                trimOrNull(req.courseCode()),
                isBlank(req.version()) ? "1.0.0" : req.version().trim(),
                trimOrNull(req.description()),
                isBlank(req.imageId()) ? "jupyter/base-notebook:latest" : req.imageId().trim(),
                bounded(req.cpuCores(), 2, 1, 64),
                bounded(req.memoryMb(), 2048, 512, 262144),
                bounded(req.gpuCount(), 0, 0, 16),
                bounded(req.ttlMinutes(), 240, 15, 1440),
                req.starterCode(),
                !Boolean.FALSE.equals(req.enabled()),
                now,
                now);
        repo.insertTemplate(template);
        return requireTemplate(template.id());
    }

    @Transactional
    public LabRepository.LabTemplate updateTemplate(UUID id, TemplateRequest req) {
        LabRepository.LabTemplate existing = requireTemplate(id);
        LabRepository.LabTemplate updated = new LabRepository.LabTemplate(
                existing.id(),
                existing.code(),
                isBlank(req.title()) ? existing.title() : req.title().trim(),
                req.courseCode() == null ? existing.courseCode() : trimOrNull(req.courseCode()),
                isBlank(req.version()) ? existing.version() : req.version().trim(),
                req.description() == null ? existing.description() : trimOrNull(req.description()),
                isBlank(req.imageId()) ? existing.imageId() : req.imageId().trim(),
                req.cpuCores() == null ? existing.cpuCores() : bounded(req.cpuCores(), existing.cpuCores(), 1, 64),
                req.memoryMb() == null ? existing.memoryMb() : bounded(req.memoryMb(), existing.memoryMb(), 512, 262144),
                req.gpuCount() == null ? existing.gpuCount() : bounded(req.gpuCount(), existing.gpuCount(), 0, 16),
                req.ttlMinutes() == null ? existing.ttlMinutes() : bounded(req.ttlMinutes(), existing.ttlMinutes(), 15, 1440),
                req.starterCode() == null ? existing.starterCode() : req.starterCode(),
                req.enabled() == null ? existing.enabled() : req.enabled(),
                existing.createdAt(),
                Instant.now());
        repo.updateTemplate(updated);
        return requireTemplate(id);
    }

    @Transactional
    public void deleteTemplate(UUID id) {
        requireTemplate(id);
        repo.deleteTemplate(id);
    }

    public List<LabRepository.LabTestCase> listCases(UUID templateId) {
        requireTemplate(templateId);
        return repo.listCases(templateId);
    }

    @Transactional
    public LabRepository.LabTestCase addCase(UUID templateId, TestCaseRequest req) {
        requireTemplate(templateId);
        if (req == null || isBlank(req.name()) || isBlank(req.expectedKeyword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "评测用例名称与期望关键字不能为空。");
        }
        LabRepository.LabTestCase c = new LabRepository.LabTestCase(
                UUID.randomUUID(),
                templateId,
                req.name().trim(),
                req.expectedKeyword().trim(),
                bounded(req.weight(), 50, 1, 100),
                req.sortOrder() == null ? 0 : req.sortOrder(),
                Instant.now());
        repo.insertCase(c);
        return c;
    }

    @Transactional
    public void deleteCase(UUID templateId, UUID caseId) {
        requireTemplate(templateId);
        if (repo.deleteCase(templateId, caseId) == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "评测用例不存在。");
        }
    }

    // ==================== 启动实验（异步投递调度器）、提交与评测 ====================

    /**
     * 学生点击“开始实验”：异步向 lqedu-scheduler 提交作业并落库 lab_submission，不阻塞等待容器就绪。
     */
    @Transactional
    public Map<String, Object> startLab(UUID templateId, StartLabRequest req) {
        LabRepository.LabTemplate template = requireTemplate(templateId);
        if (!template.enabled()) {
            throw new ApiException(HttpStatus.CONFLICT, "该实验模板已停用。");
        }
        if (req == null || req.userId() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "用户编号（userId）不能为空。");
        }
        if (academicClient != null) {
            academicClient.assertStudentCanAccessCourse(req.userId(), template.courseCode());
        }
        int priority = bounded(req.priority(), 60, 0, 100);

        LabSchedulerClient.SubmittedJob job;
        try {
            job = scheduler.submitJob(
                    req.userId(),
                    template.code(),
                    template.imageId(),
                    template.cpuCores(),
                    template.memoryMb(),
                    template.gpuCount(),
                    priority);
        } catch (RuntimeException error) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "提交计算调度作业失败：" + error.getMessage());
        }

        int maxScore = repo.listCases(templateId).stream().mapToInt(LabRepository.LabTestCase::weight).sum();
        if (maxScore <= 0) {
            maxScore = 100;
        }
        Instant now = Instant.now();
        LabRepository.LabSubmission submission = new LabRepository.LabSubmission(
                UUID.randomUUID(),
                template.id(),
                req.userId(),
                req.classId(),
                job.id(),
                job.status(),
                job.workspaceUrl(),
                template.starterCode(),
                null,
                "IN_PROGRESS",
                null,
                maxScore,
                null,
                null,
                null,
                null,
                now,
                now);
        repo.insertSubmission(submission);
        audit.recordEvent(req.userId(), "LAB_START", "lab:" + template.code(),
                "submissionId=" + submission.id() + ", jobId=" + job.id());

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("submission", submission);
        response.put("job", job);
        response.put("template", template);
        return response;
    }

    public List<LabRepository.LabSubmission> listSubmissions(UUID userId, UUID templateId, int limit) {
        return repo.listSubmissions(userId, templateId, bounded(limit, 50, 1, 200));
    }

    public LabRepository.LabSubmission getSubmission(UUID submissionId, boolean syncJob) {
        LabRepository.LabSubmission current = requireSubmission(submissionId);
        if (syncJob && current.jobId() != null) {
            Optional<LabSchedulerClient.SubmittedJob> live = scheduler.fetchJob(current.jobId());
            if (live.isPresent()) {
                repo.updateSubmissionJobState(
                        submissionId, live.get().status(), live.get().workspaceUrl(), Instant.now());
                return requireSubmission(submissionId);
            }
        }
        return current;
    }

    @Transactional
    public LabRepository.LabSubmission submit(UUID submissionId, SubmitLabRequest req) {
        requireSubmission(submissionId);
        if (req == null || isBlank(req.codeContent())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "提交代码内容不能为空。");
        }
        repo.updateSubmissionContent(submissionId, req.codeContent(), trimOrNull(req.reportSummary()), Instant.now());
        LabRepository.LabSubmission updated = requireSubmission(submissionId);
        audit.recordEvent(updated.userId(), "LAB_SUBMIT", "submission:" + submissionId,
                "templateId=" + updated.templateId());
        if (rabbitPublisher != null && rabbitPublisher.isEnabled()) {
            rabbitPublisher.publish(MqTopologyStandard.RK_LAB_SUBMISSION_SUBMITTED, null, Map.of(
                    "submissionId", submissionId.toString(),
                    "templateId", updated.templateId().toString(),
                    "userId", updated.userId().toString()
            ));
        }
        return updated;
    }

    /**
     * 自动评测：按实验模板配置的评测用例逐项匹配并计算得分，写入 GRADED 成绩。
     */
    @Transactional
    public EvaluationResponse evaluate(UUID submissionId) {
        LabRepository.LabSubmission submission = requireSubmission(submissionId);
        String code = submission.codeContent() == null ? "" : submission.codeContent();
        if (code.isBlank()) {
            throw new ApiException(HttpStatus.CONFLICT, "尚未提交实验代码，无法执行自动评测。");
        }
        List<LabRepository.LabTestCase> cases = repo.listCases(submission.templateId());
        List<CaseResult> results = new ArrayList<>();
        int score = 0;
        int maxScore = 0;
        int passedCount = 0;

        if (cases.isEmpty()) {
            maxScore = 100;
            score = 100;
            passedCount = 1;
        } else {
            for (LabRepository.LabTestCase c : cases) {
                maxScore += c.weight();
                LabSandboxEvaluator.ExecutionOutcome outcome = sandboxEvaluator.evaluateCase(code, c.expectedKeyword());
                boolean passed = outcome.passed();
                if (passed) {
                    score += c.weight();
                    passedCount++;
                }
                results.add(new CaseResult(c.id(), c.name(), c.weight(), passed));
            }
        }

        String feedback = cases.isEmpty()
                ? "无评测用例，默认通过（100/100）。"
                : "自动评测完成：通过 " + passedCount + "/" + cases.size() + " 项用例，得分 " + score + "/" + maxScore + "。";
        repo.updateSubmissionGrade(submissionId, score, maxScore, "auto-evaluator", feedback, Instant.now());
        LabRepository.LabSubmission graded = requireSubmission(submissionId);
        audit.recordEvent(graded.userId(), "LAB_EVALUATE", "submission:" + submissionId,
                "score=" + score + "/" + maxScore);
        invalidateLeaderboardAndNotifyGraded(graded, score, maxScore);
        return new EvaluationResponse(graded, score, maxScore, results);
    }

    @Transactional
    public LabRepository.LabSubmission manualGrade(UUID submissionId, ManualGradeRequest req) {
        LabRepository.LabSubmission submission = requireSubmission(submissionId);
        if (req == null || req.score() == null || req.score() < 0 || req.score() > submission.maxScore()) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "成绩必须在 0 到 " + submission.maxScore() + " 之间。");
        }
        String evaluator = isBlank(req.evaluator()) ? "teacher" : req.evaluator().trim();
        repo.updateSubmissionGrade(submissionId, req.score(), submission.maxScore(),
                evaluator, trimOrNull(req.feedback()), Instant.now());
        LabRepository.LabSubmission updated = requireSubmission(submissionId);
        invalidateLeaderboardAndNotifyGraded(updated, req.score(), submission.maxScore());
        return updated;
    }

    private void invalidateLeaderboardAndNotifyGraded(LabRepository.LabSubmission graded, int score, int maxScore) {
        if (redisClient != null && redisClient.isEnabled()) {
            redisClient.delete(CacheKeyStandard.labLeaderboard(graded.templateId().toString()));
        }
        if (rabbitPublisher != null && rabbitPublisher.isEnabled()) {
            rabbitPublisher.publish(MqTopologyStandard.RK_LAB_SUBMISSION_GRADED, null, Map.of(
                    "submissionId", graded.id().toString(),
                    "templateId", graded.templateId().toString(),
                    "userId", graded.userId().toString(),
                    "score", score,
                    "maxScore", maxScore
            ));
        }
    }

    public List<Map<String, Object>> listGrades(UUID userId, UUID templateId) {
        return repo.listSubmissions(userId, templateId, 200).stream()
                .filter(s -> "GRADED".equals(s.status()))
                .map(s -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("submissionId", s.id());
                    m.put("templateId", s.templateId());
                    m.put("userId", s.userId());
                    m.put("score", s.score());
                    m.put("maxScore", s.maxScore());
                    m.put("evaluator", s.evaluator());
                    m.put("feedback", s.feedback());
                    m.put("evaluatedAt", s.evaluatedAt());
                    return m;
                })
                .toList();
    }

    /**
     * 课程实训排行榜：按学生去重保留最高分，并按得分降序、评测时间升序排列。
     */
    public List<LeaderboardEntry> templateLeaderboard(UUID templateId, int limit) {
        requireTemplate(templateId);
        int safeLimit = Math.min(Math.max(limit, 1), 100);
        Map<UUID, LabRepository.LabSubmission> bestByUser = new LinkedHashMap<>();
        for (LabRepository.LabSubmission s : repo.listSubmissions(null, templateId, 500)) {
            if (!"GRADED".equals(s.status()) || s.score() == null) {
                continue;
            }
            LabRepository.LabSubmission existing = bestByUser.get(s.userId());
            if (existing == null || s.score() > existing.score()) {
                bestByUser.put(s.userId(), s);
            }
        }
        List<LabRepository.LabSubmission> sorted = bestByUser.values().stream()
                .sorted((a, b) -> {
                    int cmp = Integer.compare(b.score() == null ? 0 : b.score(), a.score() == null ? 0 : a.score());
                    if (cmp != 0) return cmp;
                    Instant ta = a.evaluatedAt() == null ? Instant.MAX : a.evaluatedAt();
                    Instant tb = b.evaluatedAt() == null ? Instant.MAX : b.evaluatedAt();
                    return ta.compareTo(tb);
                })
                .limit(safeLimit)
                .toList();

        List<LeaderboardEntry> entries = new ArrayList<>(sorted.size());
        for (int i = 0; i < sorted.size(); i++) {
            LabRepository.LabSubmission s = sorted.get(i);
            int score = s.score() == null ? 0 : s.score();
            double ratio = s.maxScore() > 0 ? Math.round((score * 1000.0) / s.maxScore()) / 10.0 : 0.0;
            entries.add(new LeaderboardEntry(i + 1, s.userId(), s.id(), score, s.maxScore(), ratio, s.evaluatedAt()));
        }
        return entries;
    }

    /**
     * 教师批量打分：逐条校验分值范围，返回成功与失败统计明细。
     */
    @Transactional
    public Map<String, Object> batchGrade(BatchGradeRequest request) {
        if (request == null || request.items() == null || request.items().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "批量打分列表不能为空。");
        }
        String evaluator = isBlank(request.evaluator()) ? "teacher" : request.evaluator().trim();
        int succeeded = 0;
        int failed = 0;
        List<Map<String, Object>> results = new ArrayList<>(request.items().size());
        for (BatchGradeItem item : request.items()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("submissionId", item.submissionId());
            try {
                LabRepository.LabSubmission graded = manualGrade(
                        item.submissionId(),
                        new ManualGradeRequest(item.score(), evaluator, item.feedback())
                );
                succeeded++;
                row.put("ok", true);
                row.put("score", graded.score());
            } catch (RuntimeException ex) {
                failed++;
                row.put("ok", false);
                row.put("message", ex.getMessage());
            }
            results.add(row);
        }
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("total", request.items().size());
        resp.put("succeeded", succeeded);
        resp.put("failed", failed);
        resp.put("results", results);
        return resp;
    }

    private LabRepository.LabTemplate requireTemplate(UUID id) {
        return repo.findTemplate(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "实验模板不存在。"));
    }

    private LabRepository.LabSubmission requireSubmission(UUID id) {
        return repo.findSubmission(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "实验提交记录不存在。"));
    }

    private static int bounded(Integer value, int fallback, int min, int max) {
        int actual = value == null ? fallback : value;
        if (actual < min || actual > max) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "数值超出允许范围 [" + min + ", " + max + "]");
        }
        return actual;
    }

    private static boolean isBlank(String v) {
        return v == null || v.isBlank();
    }

    private static String trimOrNull(String v) {
        return isBlank(v) ? null : v.trim();
    }
}
