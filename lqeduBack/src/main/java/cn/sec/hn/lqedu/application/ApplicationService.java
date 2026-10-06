package cn.sec.hn.lqedu.application;

import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.AuthRole;
import cn.sec.hn.lqedu.iam.IamRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * 申请服务（第 4 期子束 3）。
 *
 * <p>本期为<b>学生只读</b>：返回学生本人的申请列表。规则依据《第 4 期业务规则确认单》
 * C 部分（按推荐）：C1 6 类枚举；C2 单级审批（表已按 stage 预留）；C3 审批人管理员；
 * C4 无撤回与附件。
 */
@Service
public class ApplicationService {

    /**
     * 本模块尚未接入的能力。
     *
     * <p>由后端声明、前端原样呈现（与考试 / 竞赛 / 课表同构）：没有创建与审批入口，
     * 页面不能把「新建申请」当成「已能提交」。
     */
    private static final List<String> NOT_INTEGRATED = List.of(
            "新建申请（表单与提交接口）：未接入，入口置灰；申请创建流程后续期次落地",
            "审批执行（管理员审批台、结论回写与状态流转）：未接入；审批表按单级设计先建备用（升多级只加行）",
            "撤回与附件：未接入（按确认单 C4 本期不做：原版无此类控件；附件依赖 MinIO，属第 7 期外部依赖）"
    );

    private final ApplicationRepository repository;
    private final IamRepository iamRepository;

    public ApplicationService(ApplicationRepository repository, IamRepository iamRepository) {
        this.repository = repository;
        this.iamRepository = iamRepository;
    }

    /** 查询学生本人的申请列表。 */
    public StudentApplicationsResponse studentApplications(UUID studentId) {
        requireStudent(studentId);
        List<ApplicationItemResponse> applications = repository.listForStudent(studentId).stream()
                .map(ApplicationService::toResponse)
                .toList();
        return new StudentApplicationsResponse(studentId, applications, NOT_INTEGRATED);
    }

    private static ApplicationItemResponse toResponse(ApplicationRecord record) {
        return new ApplicationItemResponse(
                record.id(),
                record.title(),
                record.category().name(),
                record.status().name(),
                record.createdAt());
    }

    /** 归属校验：目标用户必须存在且确实持有学生角色。 */
    private void requireStudent(UUID studentId) {
        if (studentId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少学生 ID。");
        }
        iamRepository.findUserById(studentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
        if (!iamRepository.findRoles(studentId).contains(AuthRole.student)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "该用户不是学生，无法查看申请。");
        }
    }
}
