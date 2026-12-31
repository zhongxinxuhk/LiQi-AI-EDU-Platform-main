package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.AuthRole;

import cn.sec.hn.lqedu.common.dto.IdentityResponse;

import cn.sec.hn.lqedu.audit.AuditLogService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class IamController {
    private final IamService iamService;
    private final FeishuService feishuService;
    private final TodayCampusService todayCampusService;
    private final SmtpMailService smtpMailService;
    private final EmailVerificationService emailVerificationService;
    private final AuditLogService auditLogService;
    private final IamGovernanceService governanceService;

    public IamController(
            IamService iamService,
            FeishuService feishuService,
            TodayCampusService todayCampusService,
            SmtpMailService smtpMailService,
            EmailVerificationService emailVerificationService,
            AuditLogService auditLogService
    ) {
        this(iamService, feishuService, todayCampusService, smtpMailService, emailVerificationService, auditLogService, null);
    }

    @Autowired
    public IamController(
            IamService iamService,
            FeishuService feishuService,
            TodayCampusService todayCampusService,
            SmtpMailService smtpMailService,
            EmailVerificationService emailVerificationService,
            AuditLogService auditLogService,
            IamGovernanceService governanceService
    ) {
        this.iamService = iamService;
        this.feishuService = feishuService;
        this.todayCampusService = todayCampusService;
        this.smtpMailService = smtpMailService;
        this.emailVerificationService = emailVerificationService;
        this.auditLogService = auditLogService;
        this.governanceService = governanceService;
    }

    @PostMapping("/auth/password-login")
    public IdentityResponse passwordLogin(@RequestBody PasswordLoginRequest request, HttpServletRequest httpRequest) {
        try {
            if (governanceService != null) {
                governanceService.assertNotLocked(request.username());
            }
            IdentityResponse identity = iamService.passwordLogin(request);
            if (governanceService != null) {
                governanceService.onPasswordLoginSucceeded(request.username());
            }
            auditLogService.recordLogin(identity, "密码登录", true, null, request.username(), httpRequest);
            return identity;
        } catch (RuntimeException exception) {
            if (governanceService != null
                    && !(exception instanceof cn.sec.hn.lqedu.common.error.ApiException apiEx
                    && apiEx.status() == org.springframework.http.HttpStatus.TOO_MANY_REQUESTS)) {
                governanceService.onPasswordLoginFailed(request.username());
            }
            auditLogService.recordLoginFailure("密码登录", request.username(), exception.getMessage(), httpRequest);
            throw exception;
        }
    }

    @PostMapping("/auth/register")
    public IdentityResponse register(@RequestBody RegisterRequest request, HttpServletRequest httpRequest) {
        try {
            IdentityResponse identity = iamService.register(request);
            auditLogService.recordLogin(identity, "注册并登录", true, null, request.email(), httpRequest);
            return identity;
        } catch (RuntimeException exception) {
            auditLogService.recordLoginFailure("注册并登录", request.email(), exception.getMessage(), httpRequest);
            throw exception;
        }
    }

    @PostMapping("/auth/register/email-code")
    public EmailVerificationCodeResponse sendRegisterEmailCode(@RequestBody EmailVerificationCodeRequest request) {
        return emailVerificationService.sendRegistrationCode(request);
    }

    @GetMapping("/admin/iam/users")
    public UserPageResponse listUsers(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String qType,
            @RequestParam(required = false) AuthRole role,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String unit,
            @RequestParam(required = false) String collegeName,
            @RequestParam(required = false) String majorName,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int pageSize
    ) {
        return iamService.listUsers(q, qType, role, status, unit, collegeName, majorName, page, pageSize);
    }

    @PostMapping("/admin/iam/users")
    public IdentityResponse createUser(@RequestBody AdminCreateUserRequest request) {
        return iamService.createUser(request);
    }

    @GetMapping("/admin/iam/users/{id}")
    public IdentityResponse getUser(@PathVariable UUID id) {
        return iamService.getUser(id);
    }

    @PostMapping("/admin/iam/users/{id}/freeze")
    public IdentityResponse freezeUser(
            @PathVariable UUID id,
            @RequestHeader(name = "X-LQEDU-Actor-User-Id", required = false) UUID actorUserId
    ) {
        return iamService.freezeUser(id, actorUserId);
    }

    @PostMapping("/admin/iam/users/{id}/unfreeze")
    public IdentityResponse unfreezeUser(
            @PathVariable UUID id,
            @RequestHeader(name = "X-LQEDU-Actor-User-Id", required = false) UUID actorUserId
    ) {
        return iamService.unfreezeUser(id, actorUserId);
    }

    @PutMapping("/admin/iam/users/{id}")
    public IdentityResponse updateUser(@PathVariable UUID id, @RequestBody UpdateUserRequest request) {
        return iamService.updateUser(id, request);
    }

    @PutMapping("/admin/iam/users/{id}/roles")
    public IdentityResponse updateUserRoles(@PathVariable UUID id, @RequestBody UserRolesUpdateRequest request) {
        return iamService.updateUserRoles(id, request);
    }

    @PostMapping("/admin/iam/users/{id}/reset-password")
    public IdentityResponse resetUserPassword(
            @PathVariable UUID id,
            @RequestBody ResetPasswordRequest request,
            @RequestHeader(name = "X-LQEDU-Actor-User-Id", required = false) UUID actorUserId
    ) {
        return iamService.resetUserPassword(id, request, actorUserId);
    }

    @PutMapping("/admin/iam/users/{id}/profile")
    public IdentityResponse updateUserProfile(@PathVariable UUID id, @RequestBody UserProfileUpdateRequest request) {
        return iamService.updateUserProfile(id, request);
    }

    @DeleteMapping("/admin/iam/users/{id}/external-identities/{identityId}")
    public IdentityResponse unbindExternalIdentity(@PathVariable UUID id, @PathVariable UUID identityId) {
        return iamService.unbindExternalIdentity(id, identityId);
    }

    @DeleteMapping("/admin/iam/users/{id}")
    public ResponseEntity<Void> deleteUser(
            @PathVariable UUID id,
            @RequestHeader(name = "X-LQEDU-Actor-User-Id", required = false) UUID actorUserId
    ) {
        iamService.deleteUser(id, actorUserId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/admin/iam/users")
    public ResponseEntity<Void> deleteUsers(
            @RequestBody BulkDeleteUsersRequest request,
            @RequestHeader(name = "X-LQEDU-Actor-User-Id", required = false) UUID actorUserId
    ) {
        iamService.deleteUsers(request, actorUserId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/auth/feishu/authorization")
    public FeishuAuthorizationResponse feishuAuthorization(@RequestBody FeishuAuthorizationRequest request) {
        return feishuService.buildAuthorizationUrl(request);
    }

    @PostMapping("/auth/feishu/callback")
    public IdentityResponse feishuCallback(@RequestBody FeishuCallbackRequest request, HttpServletRequest httpRequest) {
        try {
            IdentityResponse identity = feishuService.loginWithCode(request);
            auditLogService.recordLogin(identity, "飞书登录", true, null, "feishu", httpRequest);
            return identity;
        } catch (RuntimeException exception) {
            auditLogService.recordLoginFailure("飞书登录", "feishu", exception.getMessage(), httpRequest);
            throw exception;
        }
    }

    @PostMapping("/auth/today-campus/authorization")
    public TodayCampusAuthorizationResponse todayCampusAuthorization(@RequestBody TodayCampusAuthorizationRequest request) {
        return todayCampusService.buildAuthorizationUrl(request);
    }

    @PostMapping("/auth/today-campus/callback")
    public IdentityResponse todayCampusCallback(@RequestBody TodayCampusCallbackRequest request, HttpServletRequest httpRequest) {
        try {
            IdentityResponse identity = todayCampusService.loginWithCode(request);
            auditLogService.recordLogin(identity, "今日校园登录", true, null, "today-campus", httpRequest);
            return identity;
        } catch (RuntimeException exception) {
            auditLogService.recordLoginFailure("今日校园登录", "today-campus", exception.getMessage(), httpRequest);
            throw exception;
        }
    }

    @GetMapping("/auth/feishu/apps")
    public List<FeishuAppOption> feishuApps() {
        return feishuService.listApps();
    }

    @GetMapping("/admin/iam/idp/feishu/apps")
    public List<FeishuAppResponse> getFeishuApps() {
        return feishuService.listAppsForAdmin();
    }

    @PutMapping("/admin/iam/idp/feishu/apps")
    public List<FeishuAppResponse> replaceFeishuApps(@RequestBody List<FeishuAppSyncItem> items) {
        return feishuService.replaceApps(items);
    }

    @GetMapping("/admin/iam/idp/feishu")
    public FeishuConfigResponse getFeishuConfig() {
        return feishuService.getConfig();
    }

    @PutMapping("/admin/iam/idp/feishu")
    public FeishuConfigResponse saveFeishuConfig(@RequestBody FeishuConfigRequest request) {
        return feishuService.saveConfig(request);
    }

    @GetMapping("/admin/iam/idp/today-campus")
    public TodayCampusConfigResponse getTodayCampusConfig() {
        return todayCampusService.getConfig();
    }

    @PutMapping("/admin/iam/idp/today-campus")
    public TodayCampusConfigResponse saveTodayCampusConfig(@RequestBody TodayCampusConfigRequest request) {
        return todayCampusService.saveConfig(request);
    }

    @GetMapping("/admin/iam/smtp")
    public List<SmtpMailConfigResponse> getSmtpMailConfig() {
        return smtpMailService.getConfigs();
    }

    @PutMapping("/admin/iam/smtp")
    public List<SmtpMailConfigResponse> saveSmtpMailConfig(@RequestBody List<SmtpMailConfigRequest> requests) {
        return smtpMailService.saveConfigs(requests);
    }

    @PostMapping("/admin/iam/smtp/test")
    public SmtpMailConfigResponse testSmtpMailConfig(@RequestBody SmtpMailTestRequest request) {
        return smtpMailService.testSend(request.serverId(), request.testEmail());
    }

    @GetMapping("/auth/health")
    public ResponseEntity<Void> health() {
        return ResponseEntity.noContent().build();
    }
}
