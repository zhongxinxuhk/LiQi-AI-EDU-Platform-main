package cn.sec.hn.lqedu.grading;

import cn.sec.hn.lqedu.assignment.AssignmentRecord;
import cn.sec.hn.lqedu.assignment.AssignmentRepository;
import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.learning.LearningEventRepository;
import cn.sec.hn.lqedu.learning.LearningEventType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;

@Service
public class GradingService {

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

    /** 真实评分器接入前拒绝自动评分，不能生成模拟成绩或学习轨迹。 */
    public List<GradingResponse> autoGradeAssignment(UUID teacherId, UUID assignmentId) {
        ensureTeacherOwnsAssignment(teacherId, assignmentId);
        throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "自动评分服务未接入，请使用人工评分。");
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