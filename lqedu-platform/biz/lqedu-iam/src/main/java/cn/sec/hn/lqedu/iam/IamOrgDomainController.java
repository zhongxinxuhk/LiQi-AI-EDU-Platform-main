package cn.sec.hn.lqedu.iam;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class IamOrgDomainController {

    private final IamOrgDomainService service;

    public IamOrgDomainController(IamOrgDomainService service) {
        this.service = service;
    }

    @GetMapping("/api/iam/me/membership")
    public IamOrgDomainService.OrgMembershipResponse getMyMembership(
            @RequestHeader("X-LQEDU-Actor-User-Id") UUID actorUserId
    ) {
        return service.getMembership(actorUserId);
    }

    @PostMapping("/api/iam/organizations/create")
    public IamOrgDomainService.OrgMembershipResponse createOrganizationDomain(
            @RequestHeader("X-LQEDU-Actor-User-Id") UUID actorUserId,
            @RequestBody IamOrgDomainService.CreateOrgDomainRequest request
    ) {
        return service.createOrganizationDomain(actorUserId, request);
    }

    @PostMapping("/api/iam/organizations/{orgId}/invitations")
    public IamOrgDomainRepository.InvitationRow createInvitation(
            @RequestHeader("X-LQEDU-Actor-User-Id") UUID actorUserId,
            @PathVariable UUID orgId,
            @RequestBody IamOrgDomainService.CreateInvitationRequest request
    ) {
        return service.createInvitation(actorUserId, orgId, request);
    }

    @PostMapping("/api/iam/invitations/{inviteCode}/accept")
    public IamOrgDomainService.OrgMembershipResponse acceptInvitation(
            @RequestHeader("X-LQEDU-Actor-User-Id") UUID actorUserId,
            @PathVariable String inviteCode,
            @RequestParam(required = false) String memberNo
    ) {
        return service.acceptInvitation(actorUserId, inviteCode, memberNo);
    }

    @PostMapping("/api/iam/role-transitions")
    public IamOrgDomainRepository.TransitionRequestRow submitRoleTransition(
            @RequestHeader("X-LQEDU-Actor-User-Id") UUID actorUserId,
            @RequestBody IamOrgDomainService.SubmitTransitionRequest request
    ) {
        return service.submitRoleTransition(actorUserId, request);
    }

    @GetMapping("/api/iam/organizations/{orgId}/role-transitions")
    public List<IamOrgDomainRepository.TransitionRequestRow> listRoleTransitions(
            @RequestHeader("X-LQEDU-Actor-User-Id") UUID actorUserId,
            @PathVariable UUID orgId,
            @RequestParam(required = false) String status
    ) {
        return service.listTransitionRequests(actorUserId, orgId, status);
    }

    @PostMapping("/api/iam/role-transitions/{requestId}/approve")
    public IamOrgDomainService.OrgMembershipResponse approveRoleTransition(
            @RequestHeader("X-LQEDU-Actor-User-Id") UUID reviewerUserId,
            @PathVariable UUID requestId,
            @RequestBody(required = false) IamOrgDomainService.ReviewTransitionRequest review
    ) {
        return service.approveRoleTransition(reviewerUserId, requestId, review);
    }

    @PostMapping("/api/iam/role-transitions/{requestId}/reject")
    public ResponseEntity<Map<String, Object>> rejectRoleTransition(
            @RequestHeader("X-LQEDU-Actor-User-Id") UUID reviewerUserId,
            @PathVariable UUID requestId,
            @RequestBody(required = false) IamOrgDomainService.ReviewTransitionRequest review
    ) {
        service.rejectRoleTransition(reviewerUserId, requestId, review);
        return ResponseEntity.ok(Map.of("rejected", true, "requestId", requestId));
    }

    @PostMapping("/api/iam/organizations/{orgId}/transfer-owner")
    public IamOrgDomainService.OrgMembershipResponse transferOrgOwner(
            @RequestHeader("X-LQEDU-Actor-User-Id") UUID currentOwnerId,
            @PathVariable UUID orgId,
            @RequestBody IamOrgDomainService.TransferOwnerRequest request
    ) {
        return service.transferOrgOwner(currentOwnerId, orgId, request);
    }

    // ==================== 内部服务间身份真源校验接口 ====================

    @PostMapping("/internal/iam/members/verify-student-eligibility")
    public List<IamOrgDomainService.StudentEligibilityItem> verifyStudentEligibility(
            @RequestBody IamOrgDomainService.StudentEligibilityRequest request
    ) {
        return service.verifyStudentEligibility(request);
    }

    @PostMapping("/internal/iam/members/bind-student-if-unassigned")
    public IamOrgDomainService.OrgMembershipResponse bindStudentIfUnassigned(
            @RequestBody IamOrgDomainService.BindStudentRequest request
    ) {
        return service.bindStudentIfUnassigned(request);
    }

    @GetMapping("/internal/iam/users/{userId}/token-version")
    public IamOrgDomainService.UserTokenVersionResponse getUserTokenVersion(@PathVariable UUID userId) {
        return service.getUserTokenVersion(userId);
    }
}
