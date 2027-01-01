package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.error.ApiException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * 机构域账户体系、单角色互斥守卫、权限提升审批流与跨服务身份真源校验服务。
 *
 * <p>核心铁律：
 * 1. 一个自然人账号在任意时刻有且仅能拥有 1 个 ACTIVE 机构域角色；
 * 2. 学生账号禁止转为或叠加教师/管理员（毕业返聘须使用教工号重新注册新账号）；
 * 3. 教师与管理员禁止降格为学生；
 * 4. 所有权限提升或域主转让均执行原子切换并递增 token_version，强制旧会话立即失效。
 */
@Service
public class IamOrgDomainService {

    public static final String ROLE_UNASSIGNED = "UNASSIGNED";
    public static final String ROLE_ORG_OWNER = "ORG_OWNER";
    public static final String ROLE_ORG_ADMIN = "ORG_ADMIN";
    public static final String ROLE_TEACHER = "TEACHER";
    public static final String ROLE_STUDENT = "STUDENT";

    private static final Set<String> INVITE_TYPES = Set.of("ORG_ADMIN", "TEACHER", "STUDENT", "CLASS_JOIN");
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    public record CreateOrgDomainRequest(
            String code,
            String name,
            String shortName,
            String unifiedSocialCreditCode,
            String primaryDomain,
            String memberNo
    ) {}

    public record OrgMembershipResponse(
            UUID userId,
            UUID organizationId,
            String orgCode,
            String orgName,
            String role,
            String status,
            String memberNo,
            String departmentName,
            int tokenVersion,
            boolean platformAdmin
    ) {}

    public record CreateInvitationRequest(
            String inviteType,
            UUID targetClassId,
            String targetEmailOrMobile,
            Integer maxUses,
            Integer expireHours
    ) {}

    public record SubmitTransitionRequest(
            UUID organizationId,
            String toRole,
            String reason,
            String evidenceUrl
    ) {}

    public record ReviewTransitionRequest(
            String comment
    ) {}

    public record TransferOwnerRequest(
            UUID targetUserId
    ) {}

    public record StudentEligibilityRequest(
            UUID organizationId,
            List<UUID> userIds
    ) {}

    public record StudentEligibilityItem(
            UUID userId,
            boolean eligible,
            String currentRole,
            UUID currentOrgId,
            String reason
    ) {}

    public record BindStudentRequest(
            UUID organizationId,
            UUID userId,
            String memberNo
    ) {}

    public record UserTokenVersionResponse(
            UUID userId,
            String status,
            UUID organizationId,
            String role,
            int tokenVersion,
            boolean platformAdmin
    ) {}

    private final IamOrgDomainRepository repository;
    private final GatewayEvictionClient gatewayEvictionClient;

    public IamOrgDomainService(IamOrgDomainRepository repository) {
        this(repository, null);
    }

    @Autowired
    public IamOrgDomainService(IamOrgDomainRepository repository, GatewayEvictionClient gatewayEvictionClient) {
        this.repository = repository;
        this.gatewayEvictionClient = gatewayEvictionClient;
    }

    private void notifyGatewayEvict(UUID userId) {
        if (gatewayEvictionClient != null && userId != null) {
            gatewayEvictionClient.evictUser(userId);
        }
    }

    public OrgMembershipResponse getMembership(UUID userId) {
        IamOrgDomainRepository.UserTokenStateRow user = requireUser(userId);
        Optional<IamOrgDomainRepository.OrgMemberRow> active = repository.findActiveMembershipByUser(userId);
        if (active.isEmpty()) {
            return new OrgMembershipResponse(
                    userId, null, null, null, ROLE_UNASSIGNED, user.status(),
                    null, null, user.tokenVersion(), user.platformAdmin()
            );
        }
        IamOrgDomainRepository.OrgMemberRow m = active.get();
        return new OrgMembershipResponse(
                userId, m.organizationId(), m.orgCode(), m.orgName(), m.role(), m.status(),
                m.memberNo(), m.departmentName(), user.tokenVersion(), user.platformAdmin()
        );
    }

    @Transactional
    public OrgMembershipResponse createOrganizationDomain(UUID actorUserId, CreateOrgDomainRequest request) {
        IamOrgDomainRepository.UserTokenStateRow user = requireActiveUser(actorUserId);
        if (repository.findActiveMembershipByUser(actorUserId).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "当前账号已归属机构域并拥有有效角色，不能重复创建机构域。");
        }
        List<String> legacyRoles = repository.findLegacyRoles(actorUserId);
        if (legacyRoles.contains("student")) {
            throw new ApiException(HttpStatus.CONFLICT, "学生账号不能创建机构域或升级为机构管理员，请使用独立账号注册。");
        }

        String code = requireText(request == null ? null : request.code(), "机构编码不能为空。").toUpperCase(Locale.ROOT);
        String name = requireText(request.name(), "机构名称不能为空。");
        String uscc = clean(request.unifiedSocialCreditCode());
        String domain = clean(request.primaryDomain());
        if (repository.orgCodeExists(code)) {
            throw new ApiException(HttpStatus.CONFLICT, "机构编码已存在：" + code);
        }
        if (uscc != null && repository.usccExists(uscc)) {
            throw new ApiException(HttpStatus.CONFLICT, "统一社会信用代码已存在。");
        }
        if (domain != null && repository.domainExists(domain)) {
            throw new ApiException(HttpStatus.CONFLICT, "机构主域名已被占用：" + domain);
        }

        IamOrgDomainRepository.OrgRow org = repository.insertOrganization(code, name, clean(request.shortName()), uscc, actorUserId);
        if (domain != null) {
            repository.insertPrimaryDomain(org.id(), domain.toLowerCase(Locale.ROOT));
        }
        repository.insertActiveMember(org.id(), actorUserId, ROLE_ORG_OWNER, clean(request.memberNo()), null);
        repository.syncAppUserSingleRole(actorUserId, "admin");
        int nextTv = repository.incrementTokenVersion(actorUserId);
        notifyGatewayEvict(actorUserId);

        return new OrgMembershipResponse(
                actorUserId, org.id(), org.code(), org.name(), ROLE_ORG_OWNER, "ACTIVE",
                clean(request.memberNo()), null, nextTv, user.platformAdmin()
        );
    }

    @Transactional
    public IamOrgDomainRepository.InvitationRow createInvitation(UUID actorUserId, UUID orgId, CreateInvitationRequest request) {
        IamOrgDomainRepository.OrgMemberRow actor = requireActiveMemberInOrg(actorUserId, orgId);
        String inviteType = requireText(request == null ? null : request.inviteType(), "邀请类型不能为空。").toUpperCase(Locale.ROOT);
        if (!INVITE_TYPES.contains(inviteType)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "不支持的邀请类型：" + inviteType);
        }
        if ("ORG_ADMIN".equals(inviteType) && !ROLE_ORG_OWNER.equals(actor.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "仅机构域主（ORG_OWNER）可邀请或任命机构管理员。");
        }
        if ("TEACHER".equals(inviteType) && !Set.of(ROLE_ORG_OWNER, ROLE_ORG_ADMIN).contains(actor.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "仅机构域主或域管理员可邀请教师入域。");
        }
        if (Set.of("STUDENT", "CLASS_JOIN").contains(inviteType)
                && !Set.of(ROLE_ORG_OWNER, ROLE_ORG_ADMIN, ROLE_TEACHER).contains(actor.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "学生账号无权发起入域或入班邀请。");
        }

        int maxUses = request.maxUses() == null ? 1 : Math.max(1, Math.min(request.maxUses(), 500));
        int expireHours = request.expireHours() == null ? 168 : Math.max(1, Math.min(request.expireHours(), 24 * 90));
        String code = generateInviteCode(inviteType);
        return repository.insertInvitation(
                orgId,
                inviteType,
                request.targetClassId(),
                code,
                clean(request.targetEmailOrMobile()),
                actorUserId,
                maxUses,
                Instant.now().plusSeconds(expireHours * 3600L)
        );
    }

    @Transactional
    public OrgMembershipResponse acceptInvitation(UUID actorUserId, String inviteCode, String memberNo) {
        IamOrgDomainRepository.UserTokenStateRow user = requireActiveUser(actorUserId);
        IamOrgDomainRepository.InvitationRow inv = repository.findInvitationByCode(requireText(inviteCode, "邀请码不能为空。"))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "邀请码不存在或已失效。"));
        if (!"ACTIVE".equals(inv.status()) || inv.usedCount() >= inv.maxUses()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "该邀请码已用完或已被撤销。");
        }
        if (inv.expiresAt() != null && inv.expiresAt().isBefore(Instant.now())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "该邀请码已过期。");
        }

        String targetRole = "CLASS_JOIN".equals(inv.inviteType()) ? ROLE_STUDENT : inv.inviteType();
        Optional<IamOrgDomainRepository.OrgMemberRow> current = repository.findActiveMembershipByUser(actorUserId);
        if (current.isPresent()) {
            IamOrgDomainRepository.OrgMemberRow m = current.get();
            if (!m.organizationId().equals(inv.organizationId())) {
                throw new ApiException(HttpStatus.CONFLICT, "当前账号已归属其他机构域，请先离域后再加入新机构。");
            }
            if (!m.role().equals(targetRole)) {
                throw new ApiException(HttpStatus.CONFLICT, "单角色互斥冲突：当前角色为 " + m.role() + "，不可通过邀请叠加或转为 " + targetRole + "。");
            }
            // Idempotent for same org + same STUDENT joining another class
            if (ROLE_STUDENT.equals(targetRole)) {
                repository.consumeInvitation(inv.id(), inv.usedCount() + 1, inv.maxUses());
                return getMembership(actorUserId);
            }
            throw new ApiException(HttpStatus.CONFLICT, "当前账号已是本机构域的 " + m.role() + "，无需重复接受邀请。");
        }

        // Prevent legacy student account from accepting teacher/admin invite
        List<String> legacyRoles = repository.findLegacyRoles(actorUserId);
        if (legacyRoles.contains("student") && !ROLE_STUDENT.equals(targetRole)) {
            throw new ApiException(HttpStatus.CONFLICT, "学生账号禁止转为教师或管理员，如毕业返聘请使用教工号重新注册新账号。");
        }

        repository.insertActiveMember(inv.organizationId(), actorUserId, targetRole, clean(memberNo), null);
        repository.syncAppUserSingleRole(actorUserId, toLegacyRole(targetRole));
        repository.consumeInvitation(inv.id(), inv.usedCount() + 1, inv.maxUses());
        int nextTv = repository.incrementTokenVersion(actorUserId);
        notifyGatewayEvict(actorUserId);

        IamOrgDomainRepository.OrgRow org = repository.findOrganizationById(inv.organizationId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "机构域不存在。"));
        return new OrgMembershipResponse(
                actorUserId, org.id(), org.code(), org.name(), targetRole, "ACTIVE",
                clean(memberNo), null, nextTv, user.platformAdmin()
        );
    }

    @Transactional
    public IamOrgDomainRepository.TransitionRequestRow submitRoleTransition(UUID actorUserId, SubmitTransitionRequest request) {
        requireActiveUser(actorUserId);
        if (request == null || request.organizationId() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "必须指定目标机构域。");
        }
        repository.findOrganizationById(request.organizationId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "目标机构域不存在。"));

        String toRole = requireText(request.toRole(), "目标角色不能为空。").toUpperCase(Locale.ROOT);
        Optional<IamOrgDomainRepository.OrgMemberRow> activeOpt = repository.findActiveMembershipByUser(actorUserId);
        String fromRole = activeOpt.map(IamOrgDomainRepository.OrgMemberRow::role).orElse(ROLE_UNASSIGNED);

        if (activeOpt.isPresent() && !activeOpt.get().organizationId().equals(request.organizationId())) {
            throw new ApiException(HttpStatus.CONFLICT, "跨机构域账号禁止直接提交角色变更，请先退出原机构域。");
        }

        validateTransitionAllowed(fromRole, toRole, repository.findLegacyRoles(actorUserId));
        return repository.insertTransitionRequest(
                request.organizationId(),
                actorUserId,
                fromRole,
                toRole,
                clean(request.reason()),
                clean(request.evidenceUrl())
        );
    }

    public List<IamOrgDomainRepository.TransitionRequestRow> listTransitionRequests(UUID actorUserId, UUID orgId, String status) {
        IamOrgDomainRepository.OrgMemberRow actor = requireActiveMemberInOrg(actorUserId, orgId);
        if (!Set.of(ROLE_ORG_OWNER, ROLE_ORG_ADMIN).contains(actor.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "仅机构域主或管理员可查看角色审批列表。");
        }
        return repository.listTransitionRequests(orgId, clean(status));
    }

    @Transactional
    public OrgMembershipResponse approveRoleTransition(UUID reviewerUserId, UUID requestId, ReviewTransitionRequest review) {
        IamOrgDomainRepository.TransitionRequestRow req = repository.findTransitionRequestById(requestId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "角色变更审批单不存在。"));
        if (!"PENDING".equals(req.status())) {
            throw new ApiException(HttpStatus.CONFLICT, "该审批单已处理，当前状态：" + req.status());
        }

        IamOrgDomainRepository.OrgMemberRow reviewer = requireActiveMemberInOrg(reviewerUserId, req.organizationId());
        if (Set.of(ROLE_ORG_ADMIN, ROLE_ORG_OWNER).contains(req.toRole()) && !ROLE_ORG_OWNER.equals(reviewer.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "升级为机构管理员或域主须由机构域主（ORG_OWNER）审批。");
        }
        if (ROLE_TEACHER.equals(req.toRole()) && !Set.of(ROLE_ORG_OWNER, ROLE_ORG_ADMIN).contains(reviewer.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "仅机构域主或管理员可审批教师资格。");
        }

        Optional<IamOrgDomainRepository.OrgMemberRow> currentOpt = repository.findActiveMembershipByUser(req.userId());
        String actualFromRole = currentOpt.map(IamOrgDomainRepository.OrgMemberRow::role).orElse(ROLE_UNASSIGNED);
        validateTransitionAllowed(actualFromRole, req.toRole(), repository.findLegacyRoles(req.userId()));

        String preservedMemberNo = currentOpt.map(IamOrgDomainRepository.OrgMemberRow::memberNo).orElse(null);
        String preservedDept = currentOpt.map(IamOrgDomainRepository.OrgMemberRow::departmentName).orElse(null);

        // Atomic single-role switch: archive previous ACTIVE member first, then insert the single new ACTIVE role
        if (currentOpt.isPresent()) {
            repository.closeActiveMember(req.userId(), "MIGRATED");
        }
        repository.insertActiveMember(req.organizationId(), req.userId(), req.toRole(), preservedMemberNo, preservedDept);
        repository.syncAppUserSingleRole(req.userId(), toLegacyRole(req.toRole()));
        repository.incrementTokenVersion(req.userId());
        notifyGatewayEvict(req.userId());
        repository.updateTransitionDecision(requestId, "APPROVED", reviewerUserId, clean(review == null ? null : review.comment()));

        return getMembership(req.userId());
    }

    @Transactional
    public void rejectRoleTransition(UUID reviewerUserId, UUID requestId, ReviewTransitionRequest review) {
        IamOrgDomainRepository.TransitionRequestRow req = repository.findTransitionRequestById(requestId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "角色变更审批单不存在。"));
        if (!"PENDING".equals(req.status())) {
            throw new ApiException(HttpStatus.CONFLICT, "该审批单已处理。");
        }
        IamOrgDomainRepository.OrgMemberRow reviewer = requireActiveMemberInOrg(reviewerUserId, req.organizationId());
        if (!Set.of(ROLE_ORG_OWNER, ROLE_ORG_ADMIN).contains(reviewer.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "无审批权限。");
        }
        repository.updateTransitionDecision(requestId, "REJECTED", reviewerUserId, clean(review == null ? null : review.comment()));
    }

    @Transactional
    public OrgMembershipResponse transferOrgOwner(UUID currentOwnerId, UUID orgId, TransferOwnerRequest request) {
        if (request == null || request.targetUserId() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "必须指定接任域主的用户 ID。");
        }
        if (currentOwnerId.equals(request.targetUserId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "不能转让给自己。");
        }
        IamOrgDomainRepository.OrgMemberRow currentOwner = requireActiveMemberInOrg(currentOwnerId, orgId);
        if (!ROLE_ORG_OWNER.equals(currentOwner.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "仅现任机构域主（ORG_OWNER）可发起域主转让。");
        }
        IamOrgDomainRepository.OrgMemberRow target = requireActiveMemberInOrg(request.targetUserId(), orgId);
        if (!ROLE_ORG_ADMIN.equals(target.role())) {
            throw new ApiException(HttpStatus.CONFLICT, "域主仅可转让给本机构域内的现役管理员（ORG_ADMIN）。");
        }

        // Atomic swap: current owner -> ORG_ADMIN, target -> ORG_OWNER, bump token_version for both
        repository.closeActiveMember(currentOwnerId, "MIGRATED");
        repository.insertActiveMember(orgId, currentOwnerId, ROLE_ORG_ADMIN, currentOwner.memberNo(), currentOwner.departmentName());
        repository.closeActiveMember(request.targetUserId(), "MIGRATED");
        repository.insertActiveMember(orgId, request.targetUserId(), ROLE_ORG_OWNER, target.memberNo(), target.departmentName());
        repository.updateOrganizationOwner(orgId, request.targetUserId());
        repository.incrementTokenVersion(currentOwnerId);
        repository.incrementTokenVersion(request.targetUserId());
        notifyGatewayEvict(currentOwnerId);
        notifyGatewayEvict(request.targetUserId());

        return getMembership(request.targetUserId());
    }

    /**
     * 教务服务内部调用：校验一批目标用户是否具备以 STUDENT 身份加入指定机构班级的资格。
     */
    public List<StudentEligibilityItem> verifyStudentEligibility(StudentEligibilityRequest request) {
        if (request == null || request.organizationId() == null || request.userIds() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "必须提供 organizationId 与 userIds。");
        }
        List<StudentEligibilityItem> results = new ArrayList<>(request.userIds().size());
        for (UUID uid : request.userIds()) {
            Optional<IamOrgDomainRepository.UserTokenStateRow> userOpt = repository.findUserTokenState(uid);
            if (userOpt.isEmpty()) {
                results.add(new StudentEligibilityItem(uid, false, "UNKNOWN", null, "用户不存在。"));
                continue;
            }
            if (!"ACTIVE".equals(userOpt.get().status())) {
                results.add(new StudentEligibilityItem(uid, false, "FROZEN", null, "用户账号已冻结或不可用。"));
                continue;
            }
            Optional<IamOrgDomainRepository.OrgMemberRow> memberOpt = repository.findActiveMembershipByUser(uid);
            if (memberOpt.isEmpty()) {
                List<String> legacy = repository.findLegacyRoles(uid);
                if (legacy.contains("teacher") || legacy.contains("admin")) {
                    results.add(new StudentEligibilityItem(uid, false, legacy.get(0).toUpperCase(Locale.ROOT), null,
                            "单角色互斥拦截：教师或管理员账号禁止作为学生加入班级。"));
                } else {
                    results.add(new StudentEligibilityItem(uid, true, ROLE_UNASSIGNED, null, "允许入班并自动定型为本域学生。"));
                }
                continue;
            }
            IamOrgDomainRepository.OrgMemberRow m = memberOpt.get();
            if (!m.organizationId().equals(request.organizationId())) {
                results.add(new StudentEligibilityItem(uid, false, m.role(), m.organizationId(),
                        "跨机构域拦截：该用户已归属其他机构域，禁止加入本机构班级。"));
            } else if (!ROLE_STUDENT.equals(m.role())) {
                results.add(new StudentEligibilityItem(uid, false, m.role(), m.organizationId(),
                        "单角色互斥拦截：该用户当前角色为 " + m.role() + "，禁止作为学生加入班级。"));
            } else {
                results.add(new StudentEligibilityItem(uid, true, ROLE_STUDENT, m.organizationId(), "本域在读学生，校验通过。"));
            }
        }
        return results;
    }

    /**
     * 教务服务内部调用：当学生确认接受班级邀请或通过入班审批时，若尚为 UNASSIGNED，则原子归属机构域并定型唯一 STUDENT 角色。
     */
    @Transactional
    public OrgMembershipResponse bindStudentIfUnassigned(BindStudentRequest request) {
        if (request == null || request.organizationId() == null || request.userId() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "必须提供 organizationId 与 userId。");
        }
        IamOrgDomainRepository.UserTokenStateRow user = requireActiveUser(request.userId());
        IamOrgDomainRepository.OrgRow org = repository.findOrganizationById(request.organizationId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "机构域不存在。"));

        Optional<IamOrgDomainRepository.OrgMemberRow> currentOpt = repository.findActiveMembershipByUser(request.userId());
        if (currentOpt.isPresent()) {
            IamOrgDomainRepository.OrgMemberRow m = currentOpt.get();
            if (!m.organizationId().equals(request.organizationId())) {
                throw new ApiException(HttpStatus.CONFLICT, "跨机构域冲突：该账号已归属其他机构域。");
            }
            if (!ROLE_STUDENT.equals(m.role())) {
                throw new ApiException(HttpStatus.CONFLICT, "单角色互斥冲突：当前角色为 " + m.role() + "，不能绑定为学生。");
            }
            return getMembership(request.userId());
        }

        List<String> legacy = repository.findLegacyRoles(request.userId());
        if (legacy.contains("teacher") || legacy.contains("admin")) {
            throw new ApiException(HttpStatus.CONFLICT, "单角色互斥冲突：教师或管理员账号不能绑定为学生。");
        }

        repository.insertActiveMember(org.id(), request.userId(), ROLE_STUDENT, clean(request.memberNo()), null);
        repository.syncAppUserSingleRole(request.userId(), "student");
        int nextTv = repository.incrementTokenVersion(request.userId());
        notifyGatewayEvict(request.userId());

        return new OrgMembershipResponse(
                request.userId(), org.id(), org.code(), org.name(), ROLE_STUDENT, "ACTIVE",
                clean(request.memberNo()), null, nextTv, user.platformAdmin()
        );
    }

    public UserTokenVersionResponse getUserTokenVersion(UUID userId) {
        IamOrgDomainRepository.UserTokenStateRow user = requireUser(userId);
        Optional<IamOrgDomainRepository.OrgMemberRow> active = repository.findActiveMembershipByUser(userId);
        return new UserTokenVersionResponse(
                user.userId(),
                user.status(),
                active.map(IamOrgDomainRepository.OrgMemberRow::organizationId).orElse(null),
                active.map(IamOrgDomainRepository.OrgMemberRow::role).orElse(ROLE_UNASSIGNED),
                user.tokenVersion(),
                user.platformAdmin()
        );
    }

    private void validateTransitionAllowed(String fromRole, String toRole, List<String> legacyRoles) {
        if (ROLE_STUDENT.equals(toRole)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "不允许通过权限变更降格为学生角色。");
        }
        if (ROLE_STUDENT.equals(fromRole) || (ROLE_UNASSIGNED.equals(fromRole) && legacyRoles.contains("student"))) {
            throw new ApiException(HttpStatus.CONFLICT, "学生账号禁止升级或转为教师/管理员角色，如毕业返聘请使用教工号重新注册新账号。");
        }
        if (fromRole.equals(toRole)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "当前已是目标角色：" + toRole);
        }
        boolean allowed = switch (fromRole) {
            case ROLE_UNASSIGNED -> ROLE_TEACHER.equals(toRole);
            case ROLE_TEACHER -> ROLE_ORG_ADMIN.equals(toRole);
            case ROLE_ORG_ADMIN -> ROLE_TEACHER.equals(toRole);
            default -> false;
        };
        if (!allowed) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "不支持的角色转换路径：" + fromRole + " -> " + toRole + "（域主转让请使用专用转让接口）。");
        }
    }

    private IamOrgDomainRepository.UserTokenStateRow requireUser(UUID userId) {
        return repository.findUserTokenState(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
    }

    private IamOrgDomainRepository.UserTokenStateRow requireActiveUser(UUID userId) {
        IamOrgDomainRepository.UserTokenStateRow user = requireUser(userId);
        if (!"ACTIVE".equals(user.status())) {
            throw new ApiException(HttpStatus.LOCKED, "当前账号已冻结或不可用。");
        }
        return user;
    }

    private IamOrgDomainRepository.OrgMemberRow requireActiveMemberInOrg(UUID userId, UUID orgId) {
        IamOrgDomainRepository.OrgMemberRow m = repository.findActiveMembershipByUser(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "当前账号尚未加入任何机构域。"));
        if (!m.organizationId().equals(orgId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "无权跨机构域操作。");
        }
        return m;
    }

    private String toLegacyRole(String domainRole) {
        return switch (domainRole) {
            case ROLE_ORG_OWNER, ROLE_ORG_ADMIN -> "admin";
            case ROLE_TEACHER -> "teacher";
            default -> "student";
        };
    }

    private String generateInviteCode(String inviteType) {
        String prefix = switch (inviteType) {
            case "ORG_ADMIN" -> "ADM";
            case "TEACHER" -> "TCH";
            case "CLASS_JOIN" -> "CLS";
            default -> "STU";
        };
        StringBuilder sb = new StringBuilder(prefix).append("-");
        for (int i = 0; i < 8; i++) {
            sb.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
        }
        return sb.toString();
    }

    private String requireText(String value, String message) {
        String cleaned = clean(value);
        if (cleaned == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
        return cleaned;
    }

    private String clean(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
