package cn.sec.hn.lqedu.exam;

import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.AuthRole;
import cn.sec.hn.lqedu.iam.IamRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * 考试考核服务（第 4 期子束 1）。
 *
 * <p>学生列表按「课程 ↔ 班级」绑定做可见性过滤，每场考试的学生视角
 * 状态由「时间窗 + 本人提交」推导（SQL 一次算清）。规则依据《第 4 期业务规则确认单》
 * （按推荐）：教师创建、挂课程、无重考、客观题自动判 / 编程与主观题评分未接入。
 */
@Service
public class ExamService {

    /**
     * 本模块尚未接入的能力。
     *
     * <p>由后端声明、前端原样呈现（与课表 / 学业档案同构），禁止前端凭印象自写：
     * 含主观题或编程题的交卷保持待评分，页面不能把「已交」当成「已判」。
     */
    private static final List<String> NOT_INTEGRATED = List.of(
            "编程题 / 主观题自动评分执行器未接入：交卷后等待教师人工评阅，不生成模拟分数",
            "独立题库、重考、及格线与监考未接入；首次开考由服务端计时，答案自动保存，到时按已保存答案自动收卷",
            "评分草稿与成绩复核改分未接入；教师可一次性完成全部人工评阅并发布成绩，已发布成绩不可重复评阅"
    );

    private final ExamRepository repository;
    private final IamRepository iamRepository;

    public ExamService(ExamRepository repository, IamRepository iamRepository) {
        this.repository = repository;
        this.iamRepository = iamRepository;
    }

    /** 查询学生的考试列表（含学生视角状态）。 */
    public StudentExamsResponse studentExams(UUID studentId) {
        requireStudent(studentId);
        List<ExamItemResponse> exams = repository.listForStudent(studentId).stream()
                .map(ExamService::toResponse)
                .toList();
        return new StudentExamsResponse(studentId, exams, NOT_INTEGRATED);
    }

    private static ExamItemResponse toResponse(ExamRecord record) {
        return new ExamItemResponse(
                record.id(),
                record.title(),
                record.durationMinutes(),
                record.totalScore(),
                record.studentStatus().name(),
                record.score(),
                record.startAt());
    }

    /** 归属校验：目标用户必须存在且确实持有学生角色。 */
    private void requireStudent(UUID studentId) {
        if (studentId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少学生 ID。");
        }
        iamRepository.findUserById(studentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
        if (!iamRepository.findRoles(studentId).contains(AuthRole.student)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "该用户不是学生，无法查看考试。");
        }
    }
}
