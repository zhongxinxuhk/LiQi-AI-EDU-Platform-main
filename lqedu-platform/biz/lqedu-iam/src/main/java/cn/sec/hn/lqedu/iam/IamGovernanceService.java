package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.AuthRole;
import cn.sec.hn.lqedu.common.dto.IdentityResponse;
import cn.sec.hn.lqedu.common.error.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class IamGovernanceService {

    public record RoleSummaryResponse(
            String role,
            String name,
            String description,
            long totalUsers,
            long activeUsers,
            long frozenUsers,
            List<String> permissions
    ) {}

    public record BatchImportUsersRequest(
            boolean skipExisting,
            List<AdminCreateUserRequest> users
    ) {}

    public record BatchImportItemResult(
            int index,
            String username,
            String outcome,
            String userId,
            String message
    ) {}

    public record BatchImportUsersResponse(
            int total,
            int created,
            int skipped,
            int failed,
            List<BatchImportItemResult> results
    ) {}

    public record SecurityPolicyRequest(
            Integer maxLoginAttempts,
            Integer lockoutMinutes,
            Integer minPasswordLength,
            Boolean requireStrongPassword,
            Integer sessionTimeoutMinutes
    ) {}

    public record SecurityPolicyResponse(
            int maxLoginAttempts,
            int lockoutMinutes,
            int minPasswordLength,
            boolean requireStrongPassword,
            int sessionTimeoutMinutes,
            Instant updatedAt
    ) {}

    public record LockoutItemResponse(
            String username,
            int failedAttempts,
            boolean currentlyLocked,
            Instant lockedUntil,
            Instant lastFailedAt
    ) {}

    private static final int MAX_BATCH_SIZE = 500;

    private final IamGovernanceRepository governanceRepository;
    private final IamService iamService;

    public IamGovernanceService(IamGovernanceRepository governanceRepository, IamService iamService) {
        this.governanceRepository = governanceRepository;
        this.iamService = iamService;
    }

    public List<RoleSummaryResponse> listRoleSummaries() {
        Map<String, IamGovernanceRepository.RoleCountRow> counts = governanceRepository.summarizeRoleCounts();
        return List.of(
                buildRoleSummary(
                        AuthRole.admin.name(),
                        "平台管理员",
                        "拥有租户用户治理、教务统筹、算力调度、审计合规与全局系统配置权限。",
                        counts.get(AuthRole.admin.name()),
                        List.of("iam:user:manage", "iam:idp:config", "academic:manage", "compute:manage", "audit:read")
                ),
                buildRoleSummary(
                        AuthRole.teacher.name(),
                        "授课教师",
                        "负责教学班级管理、课程与实验模板发布、课堂巡检与学生作品批改。",
                        counts.get(AuthRole.teacher.name()),
                        List.of("academic:class:teach", "lab:template:manage", "lab:grade:write", "classroom:monitor")
                ),
                buildRoleSummary(
                        AuthRole.student.name(),
                        "在校学生",
                        "可加入教学班级、启动实训容器工作空间、提交实验报告与查看个人成绩。",
                        counts.get(AuthRole.student.name()),
                        List.of("academic:class:join", "lab:workspace:run", "lab:submission:write", "profile:self")
                )
        );
    }

    public BatchImportUsersResponse batchImportUsers(BatchImportUsersRequest request) {
        if (request == null || request.users() == null || request.users().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "批量导入用户列表不能为空。");
        }
        if (request.users().size() > MAX_BATCH_SIZE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "单次批量导入最多支持 " + MAX_BATCH_SIZE + " 条记录。");
        }

        int created = 0;
        int skipped = 0;
        int failed = 0;
        List<BatchImportItemResult> results = new ArrayList<>(request.users().size());

        for (int i = 0; i < request.users().size(); i++) {
            AdminCreateUserRequest item = request.users().get(i);
            String uname = item == null || item.username() == null ? "" : item.username().trim();
            if (item == null || uname.isBlank()) {
                failed++;
                results.add(new BatchImportItemResult(i, uname, "FAILED", null, "用户名不能为空。"));
                continue;
            }
            try {
                IdentityResponse saved = iamService.createUser(item);
                created++;
                results.add(new BatchImportItemResult(i, uname, "CREATED", saved.userId().toString(), "创建成功"));
            } catch (ApiException ex) {
                if (ex.status() == HttpStatus.CONFLICT && request.skipExisting()) {
                    skipped++;
                    results.add(new BatchImportItemResult(i, uname, "SKIPPED", null, "账号已存在，已跳过"));
                } else {
                    failed++;
                    results.add(new BatchImportItemResult(i, uname, "FAILED", null, ex.getMessage()));
                }
            } catch (RuntimeException ex) {
                failed++;
                results.add(new BatchImportItemResult(i, uname, "FAILED", null, ex.getMessage()));
            }
        }

        return new BatchImportUsersResponse(request.users().size(), created, skipped, failed, results);
    }

    public SecurityPolicyResponse getSecurityPolicy() {
        return toPolicyResponse(governanceRepository.getSecurityPolicy());
    }

    public SecurityPolicyResponse updateSecurityPolicy(SecurityPolicyRequest request) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "安全策略请求体不能为空。");
        }
        IamGovernanceRepository.SecurityPolicyRecord current = governanceRepository.getSecurityPolicy();
        int maxAttempts = request.maxLoginAttempts() == null ? current.maxLoginAttempts() : request.maxLoginAttempts();
        int lockoutMinutes = request.lockoutMinutes() == null ? current.lockoutMinutes() : request.lockoutMinutes();
        int minPwdLen = request.minPasswordLength() == null ? current.minPasswordLength() : request.minPasswordLength();
        boolean strongPwd = request.requireStrongPassword() == null ? current.requireStrongPassword() : request.requireStrongPassword();
        int sessionTimeout = request.sessionTimeoutMinutes() == null ? current.sessionTimeoutMinutes() : request.sessionTimeoutMinutes();

        if (maxAttempts < 3 || maxAttempts > 20) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "最大失败登录次数须在 3 ~ 20 之间。");
        }
        if (lockoutMinutes < 1 || lockoutMinutes > 1440) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "账号锁定时长须在 1 ~ 1440 分钟之间。");
        }
        if (minPwdLen < 6 || minPwdLen > 32) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "最小密码长度须在 6 ~ 32 之间。");
        }
        if (sessionTimeout < 15 || sessionTimeout > 10080) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "会话超时时间须在 15 ~ 10080 分钟之间。");
        }

        return toPolicyResponse(governanceRepository.upsertSecurityPolicy(
                maxAttempts, lockoutMinutes, minPwdLen, strongPwd, sessionTimeout));
    }

    public void assertNotLocked(String username) {
        if (username == null || username.isBlank()) {
            return;
        }
        Optional<IamGovernanceRepository.LoginLockoutRecord> rec = governanceRepository.findLockout(username.trim());
        if (rec.isPresent() && rec.get().lockedUntil() != null && rec.get().lockedUntil().isAfter(Instant.now())) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "连续登录失败次数过多，账号已临时锁定，请稍后再试或联系管理员解锁。");
        }
    }

    public void onPasswordLoginFailed(String username) {
        if (username == null || username.isBlank()) {
            return;
        }
        IamGovernanceRepository.SecurityPolicyRecord policy = governanceRepository.getSecurityPolicy();
        governanceRepository.recordFailure(username.trim(), policy.maxLoginAttempts(), policy.lockoutMinutes());
    }

    public void onPasswordLoginSucceeded(String username) {
        if (username == null || username.isBlank()) {
            return;
        }
        governanceRepository.clearLockout(username.trim());
    }

    public List<LockoutItemResponse> listLockouts() {
        Instant now = Instant.now();
        return governanceRepository.listLockouts().stream()
                .map(r -> new LockoutItemResponse(
                        r.username(),
                        r.failedAttempts(),
                        r.lockedUntil() != null && r.lockedUntil().isAfter(now),
                        r.lockedUntil(),
                        r.lastFailedAt()
                ))
                .toList();
    }

    public void unlockAccount(String username) {
        if (username == null || username.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "用户名不能为空。");
        }
        governanceRepository.clearLockout(username.trim());
    }

    private RoleSummaryResponse buildRoleSummary(
            String role,
            String name,
            String description,
            IamGovernanceRepository.RoleCountRow row,
            List<String> permissions
    ) {
        return new RoleSummaryResponse(
                role,
                name,
                description,
                row == null ? 0L : row.totalUsers(),
                row == null ? 0L : row.activeUsers(),
                row == null ? 0L : row.frozenUsers(),
                permissions
        );
    }

    private SecurityPolicyResponse toPolicyResponse(IamGovernanceRepository.SecurityPolicyRecord r) {
        return new SecurityPolicyResponse(
                r.maxLoginAttempts(),
                r.lockoutMinutes(),
                r.minPasswordLength(),
                r.requireStrongPassword(),
                r.sessionTimeoutMinutes(),
                r.updatedAt()
        );
    }
}
