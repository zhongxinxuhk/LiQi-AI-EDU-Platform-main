package cn.sec.hn.lqedu.profile;

import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.AuthRole;
import cn.sec.hn.lqedu.iam.IamRepository;
import cn.sec.hn.lqedu.learning.LearningEventRecord;
import cn.sec.hn.lqedu.learning.LearningEventRepository;
import cn.sec.hn.lqedu.learning.LearningEventType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 学生个人中心聚合服务。
 *
 * <p>设计原则（沿用第 1 / 2 期）：
 * <ol>
 *   <li><b>只算能算的</b>：作业均分来自 {@code edu_submission}，已发布考试均分来自 {@code edu_exam_submission}；
 *       学分 / 绩点因为没有课程学分字段而<b>算不出来</b>，走 {@code notIntegrated}，不编。</li>
 *   <li><b>null 与 0 语义分开</b>：尚无成绩是 {@code null}（前端显示「暂无成绩」），
 *       不是 0 分。</li>
 *   <li><b>归属校验下沉到 Service 且只有一个入口</b>，Controller 不做权限判断，
 *       也不接受前端传入的其它过滤维度。</li>
 * </ol>
 */
@Service
public class StudentProfileService {

    /** 学习轨迹返回条数上限。个人中心是概览视图，不做分页（完整轨迹属后续期次）。 */
    private static final int RECENT_EVENT_LIMIT = 20;

    /**
     * 本模块涉及但尚无数据源的能力。
     *
     * <p>第 1 条与第 2 条是同一个根因：全库没有任何「学分」字段
     * （{@code edu_course} 只有 id/编码/名称/描述/状态），也没有绩点换算规则。
     * 因此 GPA 与学分进度<b>在数据层面无法计算</b>，只能如实声明。
     */
    private static final List<String> NOT_INTEGRATED = List.of(
            "学业绩点（GPA）：课程学分字段与绩点换算规则均未维护，无法计算，未接入",
            "学分进度（已修学分 / 总学分）：培养方案与课程学分未维护，未接入",
            "成绩口径：作业与已发布考试分别统计，实验和项目未纳入聚合",
            "已修课程口径：当前统计的是「已有作业批改成绩的课程数」，与培养方案口径的「已修课程」不完全一致",
            "学习轨迹覆盖范围：当前仅记录「提交作业」与「作业评分」两类真实事件，其余学习行为尚未写入"
    );

    private final StudentProfileRepository repository;
    private final LearningEventRepository learningEventRepository;
    private final CourseRepository courseRepository;
    private final IamRepository iamRepository;

    public StudentProfileService(StudentProfileRepository repository,
                                 LearningEventRepository learningEventRepository,
                                 CourseRepository courseRepository,
                                 IamRepository iamRepository) {
        this.repository = repository;
        this.learningEventRepository = learningEventRepository;
        this.courseRepository = courseRepository;
        this.iamRepository = iamRepository;
    }

    /**
     * 聚合学生个人中心数据。
     *
     * @param studentId 学生 ID（由 BFF 用会话身份填充）
     */
    public StudentProfileSummaryResponse summary(UUID studentId) {
        requireStudent(studentId);

        List<CourseGradeRecord> gradeRecords = repository.listCourseGrades(studentId);

        BigDecimal scoreSum = BigDecimal.ZERO;
        BigDecimal totalSum = BigDecimal.ZERO;
        int submissionCount = 0;
        int gradedSubmissionCount = 0;
        int gradedCourseCount = 0;
        for (CourseGradeRecord record : gradeRecords) {
            submissionCount += record.submittedCount();
            gradedSubmissionCount += record.gradedCount();
            if (record.gradedCount() > 0) {
                gradedCourseCount++;
                scoreSum = scoreSum.add(record.scoreSum());
                totalSum = totalSum.add(record.totalSum());
            }
        }

        List<CourseExamGradeResponse> examGrades = new ArrayList<>();
        int examGradedCount = 0;
        BigDecimal examScoreSum = BigDecimal.ZERO;
        BigDecimal examTotalSum = BigDecimal.ZERO;
        for (var exam : repository.listExamGrades(studentId)) {
            examGradedCount += exam.gradedCount();
            examScoreSum = examScoreSum.add(exam.scoreSum());
            examTotalSum = examTotalSum.add(exam.totalSum());
            examGrades.add(new CourseExamGradeResponse(exam.courseId(), exam.courseCode(), exam.courseName(),
                    exam.gradedCount(), weightedAverage(exam.scoreSum(), exam.totalSum())));
        }

        ScoreSummaryResponse score = new ScoreSummaryResponse(
                weightedAverage(scoreSum, totalSum),
                gradedCourseCount,
                // 在学课程数复用既有可见性 SQL，避免把「课程↔班级↔学生」规则写第二遍
                courseRepository.listCoursesForStudent(studentId).size(),
                submissionCount,
                gradedSubmissionCount,
                submissionCount - gradedSubmissionCount,
                examGradedCount,
                weightedAverage(examScoreSum, examTotalSum));

        List<CourseGradeResponse> grades = gradeRecords.stream()
                .map(StudentProfileService::toResponse)
                .toList();

        List<LearningEventResponse> events = learningEventRepository
                .listRecent(studentId, RECENT_EVENT_LIMIT).stream()
                .map(StudentProfileService::toResponse)
                .toList();

        return new StudentProfileSummaryResponse(studentId, score, grades, events, NOT_INTEGRATED, examGrades);
    }

    /** 百分制加权均分；满分合计为 0 时返回 null（表示「没有可算的成绩」而非 0 分）。 */
    private static BigDecimal weightedAverage(BigDecimal scoreSum, BigDecimal totalSum) {
        if (totalSum == null || totalSum.signum() <= 0) {
            return null;
        }
        return scoreSum.multiply(BigDecimal.valueOf(100))
                .divide(totalSum, 2, RoundingMode.HALF_UP);
    }

    private static CourseGradeResponse toResponse(CourseGradeRecord record) {
        return new CourseGradeResponse(
                record.courseId(),
                record.courseCode(),
                record.courseName(),
                record.submittedCount(),
                record.gradedCount(),
                record.averageScore());
    }

    private static LearningEventResponse toResponse(LearningEventRecord record) {
        LearningEventType type = LearningEventType.parse(record.eventType());
        return new LearningEventResponse(
                record.id(),
                record.eventType(),
                type == null ? null : type.label(),
                record.objectType(),
                record.objectId(),
                record.objectTitle(),
                record.courseId(),
                record.courseName(),
                record.createdAt());
    }

    /** 归属校验：目标用户必须存在且确实持有学生角色（与第 1 / 2 期同构）。 */
    private void requireStudent(UUID studentId) {
        if (studentId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少学生 ID。");
        }
        iamRepository.findUserById(studentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
        if (!iamRepository.findRoles(studentId).contains(AuthRole.student)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "该用户不是学生，无法查看学业档案。");
        }
    }
}
