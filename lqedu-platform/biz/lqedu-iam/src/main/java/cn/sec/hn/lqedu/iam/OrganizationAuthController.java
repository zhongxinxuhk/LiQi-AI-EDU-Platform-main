package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.audit.AuditLogService;
import cn.sec.hn.lqedu.common.dto.IdentityResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 组织 → 身份源登录入口 [TD-7.4.6]。新前端只传 orgCode + idpId。
 */
@RestController
@RequestMapping("/api/auth")
public class OrganizationAuthController {

    private final OrganizationAuthService authService;
    private final AuditLogService auditLogService;

    public OrganizationAuthController(OrganizationAuthService authService, AuditLogService auditLogService) {
        this.authService = authService;
        this.auditLogService = auditLogService;
    }

    @GetMapping("/organizations")
    public List<OrganizationAuthView> organizations() {
        return authService.listOrganizations();
    }

    @GetMapping("/organizations/resolve")
    public ResponseEntity<OrganizationAuthView> resolve(@RequestParam String email) {
        return authService.resolveByEmail(email)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/authorize")
    public IdpAuthorizationResponse authorize(@RequestBody IdpAuthorizeRequest request) {
        return authService.authorize(request);
    }

    @PostMapping("/callback")
    public IdentityResponse callback(@RequestBody IdpCallbackRequest request, HttpServletRequest httpRequest) {
        String target = request.orgCode() + "/" + request.idpId();
        try {
            IdentityResponse identity = authService.callback(request);
            auditLogService.recordLogin(identity, "身份源登录", true, null, target, httpRequest);
            return identity;
        } catch (RuntimeException exception) {
            auditLogService.recordLoginFailure("身份源登录", target, exception.getMessage(), httpRequest);
            throw exception;
        }
    }
}