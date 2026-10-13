package cn.sec.hn.lqedu.application;

import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.AuthRole;
import cn.sec.hn.lqedu.iam.IamRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * 申请服务（第 4 期子束 3）。
 *
 * <p>支持学生创建、本人查询与管理员单级审批。规则依据《第 4 期业务规则确认单》
 * C 部分（按推荐）：C1 6 类枚举；C2 单级审批（表已按 stage 预留）；C3 审批人管理员；
 * C4 无撤回与附件。
 */
@Service
public class ApplicationService {

    /**
     * 本模块尚未接入的能力。
     *
     * <p>审批结论不代表外部资源已发放；将真实审批与尚未接入的履约分开声明。
     */
    private static final List<String> NOT_INTEGRATED = List.of(
            "资源自动执行：未接入；审批通过仅记录管理员结论，不自动发放算力、开通环境或调整权限",
            "审批结果主动通知：未接入，请在申请详情中查看审批意见与时间",
            "撤回与附件：未接入（按确认单 C4 本期不做：原版无此类控件；附件依赖 MinIO，属第 7 期外部依赖）"
    );

    private final ApplicationRepository repository;
    private final IamRepository iamRepository;

    public ApplicationService(ApplicationRepository repository, IamRepository iamRepository) {
        this.repository = repository;
        this.iamRepository = iamRepository;
    }

    @Transactional
    public ApplicationDetailResponse create(UUID studentId, ApplicationCreateRequest request) {
        requireStudent(studentId);
        if (request == null) throw badRequest("缺少申请内容。");
        String title = requiredText(request.title(), 200, "申请标题");
        String detail = requiredText(request.detail(), 5000, "申请说明");
        String category = request.category();
        try {
            ApplicationCategory.valueOf(category == null ? "" : category);
        } catch (IllegalArgumentException exception) {
            throw badRequest("申请类别不合法。");
        }
        return repository.findDetail(repository.create(studentId, title, category, detail), studentId).orElseThrow();
    }

    public ApplicationDetailResponse studentDetail(UUID studentId, UUID applicationId) {
        requireStudent(studentId);
        return repository.findDetail(applicationId, studentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "申请不存在。"));
    }

    public ApplicationPageResponse adminList(String status, int page, int pageSize) {
        String filter = status == null || status.isBlank() ? null : status;
        if (filter != null) {
            try { ApplicationStatus.valueOf(filter); }
            catch (IllegalArgumentException exception) { throw badRequest("申请状态不合法。"); }
        }
        int normalizedPage = Math.max(1, page);
        int size = Math.min(100, Math.max(1, pageSize));
        return new ApplicationPageResponse(repository.listForAdmin(filter, size, (long) (normalizedPage - 1) * size),
                repository.countForAdmin(filter), normalizedPage, size);
    }

    @Transactional
    public ApplicationDetailResponse review(UUID reviewerId, UUID applicationId, ApplicationReviewRequest request) {
        if (reviewerId == null || !iamRepository.findRoles(reviewerId).contains(AuthRole.admin)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "仅管理员可审批申请。");
        }
        if (request == null || !("APPROVED".equals(request.decision()) || "REJECTED".equals(request.decision()))) {
            throw badRequest("审批结论只能为通过或驳回。");
        }
        String comment = requiredText(request.comment(), 2000, "审批意见");
        if (!repository.decide(applicationId, request.decision())) {
            if (repository.findDetail(applicationId, null).isEmpty()) {
                throw new ApiException(HttpStatus.NOT_FOUND, "申请不存在。");
            }
            throw new ApiException(HttpStatus.CONFLICT, "申请已审批，请刷新查看最新结果。");
        }
        repository.recordReview(applicationId, reviewerId, request.decision(), comment);
        return repository.findDetail(applicationId, null).orElseThrow();
    }

    private static String requiredText(String value, int maxLength, String label) {
        if (value == null || value.isBlank()) throw badRequest(label + "不能为空。");
        String text = value.strip();
        if (text.length() > maxLength) throw badRequest(label + "不能超过 " + maxLength + " 字符。");
        return text;
    }

    private static ApiException badRequest(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, message);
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
