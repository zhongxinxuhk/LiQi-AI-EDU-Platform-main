package cn.sec.hn.lqedu.ai.scoring;

import cn.sec.hn.lqedu.grading.GradingRepository;
import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * 评分引擎：评分 Job 生命周期管理。
 * 当前没有真实执行器，创建任务返回 503 且不落库；未来提交 Kubernetes 评分 Job，
 * 由回调完成 Job 结果回填，字段与状态机保持不变。
 */
@Service
public class ScoringEngineService {
    private final ScoringJobRepository repository;
    private final GradingRepository gradingRepository;
    private final CourseRepository courseRepository;

    public ScoringEngineService(ScoringJobRepository repository,
                                GradingRepository gradingRepository,
                                CourseRepository courseRepository) {
        this.repository = repository;
        this.gradingRepository = gradingRepository;
        this.courseRepository = courseRepository;
    }

    @Transactional
    public ScoringJobRecord enqueue(UUID teacherId, UUID submissionId) {
        GradingRepository.SubmissionContext context = requireSubmission(submissionId);
        ensureTeacherOwnsCourse(teacherId, context.courseId());
        throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "评分执行器未接入，暂无法创建评分任务。");
    }

    public ScoringJobRecord getJob(UUID teacherId, UUID jobId) {
        ScoringJobRecord job = repository.findById(jobId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "评分任务不存在。"));
        GradingRepository.SubmissionContext context = requireSubmission(job.submissionId());
        ensureTeacherOwnsCourse(teacherId, context.courseId());
        return job;
    }

    public List<ScoringJobRecord> listJobs(UUID teacherId, UUID submissionId) {
        GradingRepository.SubmissionContext context = requireSubmission(submissionId);
        ensureTeacherOwnsCourse(teacherId, context.courseId());
        return repository.listBySubmission(submissionId);
    }

    private GradingRepository.SubmissionContext requireSubmission(UUID submissionId) {
        if (submissionId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "提交不能为空。");
        }
        return gradingRepository.findSubmissionContext(submissionId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "提交不存在。"));
    }

    private void ensureTeacherOwnsCourse(UUID teacherId, UUID courseId) {
        if (teacherId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "教师不能为空。");
        }
        if (!courseRepository.teacherOwnsCourse(courseId, teacherId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "教师只能触发本人课程的评分任务。");
        }
    }
}