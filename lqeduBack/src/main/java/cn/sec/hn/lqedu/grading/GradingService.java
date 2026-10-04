package cn.sec.hn.lqedu.grading;

import cn.sec.hn.lqedu.assignment.AssignmentRecord;
import cn.sec.hn.lqedu.assignment.AssignmentRepository;
import cn.sec.hn.lqedu.assignment.SubmissionRecord;
import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.learning.LearningEventRepository;
import cn.sec.hn.lqedu.learning.LearningEventType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class GradingService {
    /** Mock 评分参考长度：内容达到该长度视为满分。真实评分引擎接入后替换。 */
    private static final int MOCK_FULL_LENGTH = 500;

    private final GradingRepository repository;
    private final AssignmentRepository assignmentRepository;
    private final CourseRepository courseRepository;
    private final LearningEventRepository learningEventRepository;

    public GradingService(GradingRepository repository,
                          AssignmentRepository assignmentRepository,
                          CourseRepository courseRepository,
                          LearningEventRepository learningEventRepository) {
        this.repository = repository;
        this.assignmentRepository = assignmentRepository;
        this.courseRepository = courseRepository;
        this.learningEventRepository = learningEventRepository;
    }

    /** 人工评分：教师对单一提交打分并填写评语。 */
    @Transactional
    public GradingResponse manualGrade(UUID teacherId, UUID submissionId, GradeSubmissionRequest request) {
        GradingRepository.SubmissionContext context = ensureTeacherOwnsSubmission(teacherId, submissionId);
        BigDecimal score = normalizeManualScore(request.score(), context.totalScore());
        repository.updateSubmissionGrade(submissionId, score, clean(request.feedback()), teacherId);
        GradingRecord record = repository.recordGrading(submissionId, "MANUAL", score, clean(request.feedback()));
        // 学习轨迹记在「提交者」名下：教师的评分动作，构成该学生的一条学习记录
        learningEventRepository.record(context.submission().studentId(),
                LearningEventType.ASSIGNMENT_GRADED, context.submission().assignmentId());
        return toResponse(record);
    }

    /**
     * 自动评测（Mock）：对作业下所有未评分提交按确定性规则打分。
     * 真实环境就绪后此处切换为提交 Kubernetes 评分 Job（评分 Pod + pytest/nbgrader）。
     */
    @Transactional
    public List<GradingResponse> autoGradeAssignment(UUID teacherId, UUID assignmentId) {
        AssignmentRecord assignment = ensureTeacherOwnsAssignment(teacherId, assignmentId);
        List<SubmissionRecord> submissions = repository.listUngradedSubmissions(assignmentId);
        List<GradingResponse> results = new ArrayList<>();
        for (SubmissionRecord submission : submissions) {
            BigDecimal score = mockScore(submission.content(), assignment.totalScore());
            String detail = "Mock 自动评分（评分 Pod 接入前）：按提交内容长度比例计算。";
            repository.updateSubmissionGrade(submission.id(), score, detail, teacherId);
            GradingRecord record = repository.recordGrading(submission.id(), "AUTO", score, detail);
            // 每条被自动评分的提交都产生一条轨迹，与人工评分保持同一口径
            learningEventRepository.record(submission.studentId(),
                    LearningEventType.ASSIGNMENT_GRADED, assignmentId);
            results.add(toResponse(record));
        }
        return results;
    }

    /** Mock 评分规则：内容长度 / 500 按比例给分，保留两位小数。评分引擎任务复用。 */
    public BigDecimal mockScore(String content, BigDecimal totalScore) {
        if (totalScore == null || totalScore.signum() <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (content == null || content.isBlank()) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        int length = Math.min(content.trim().length(), MOCK_FULL_LENGTH);
        double ratio = (double) length / MOCK_FULL_LENGTH;
        return totalScore.multiply(BigDecimal.valueOf(ratio)).setScale(2, RoundingMode.HALF_UP);
    }

    /* ── 校验辅助 ── */

    private GradingRepository.SubmissionContext ensureTeacherOwnsSubmission(UUID teacherId, UUID submissionId) {
        return ensureTeacherOwnsSubmission(teacherId, requireSubmission(submissionId));
    }

    private GradingRepository.SubmissionContext ensureTeacherOwnsSubmission(
            UUID teacherId, GradingRepository.SubmissionContext context) {
        ensureTeacherOwnsCourse(teacherId, context.courseId());
        return context;
    }

    private AssignmentRecord ensureTeacherOwnsAssignment(UUID teacherId, UUID assignmentId) {
        AssignmentRecord assignment = requireAssignment(assignmentId);
        ensureTeacherOwnsCourse(teacherId, assignment.courseId());
        return assignment;
    }

    private void ensureTeacherOwnsCourse(UUID teacherId, UUID courseId) {
        if (teacherId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "教师不能为空。");
        }
        if (!courseRepository.teacherOwnsCourse(courseId, teacherId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "教师只能批改本人课程的提交。");
        }
    }

    private GradingRepository.SubmissionContext requireSubmission(UUID submissionId) {
        if (submissionId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "提交不能为空。");
        }
        return repository.findSubmissionContext(submissionId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "提交不存在。"));
    }

    private AssignmentRecord requireAssignment(UUID assignmentId) {
        if (assignmentId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "作业不能为空。");
        }
        return assignmentRepository.findAssignmentById(assignmentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "作业不存在。"));
    }

    private static BigDecimal normalizeManualScore(BigDecimal score, BigDecimal totalScore) {
        if (score == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "分数不能为空。");
        }
        if (score.signum() < 0 || score.compareTo(totalScore) > 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "分数必须在 0 到 " + totalScore + " 之间。");
        }
        return score.setScale(2, RoundingMode.HALF_UP);
    }

    private static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private GradingResponse toResponse(GradingRecord record) {
        return new GradingResponse(
                record.id(), record.submissionId(), record.mode(), record.score(),
                record.detail(), record.status(), record.createdAt(), record.finishedAt());
    }
}