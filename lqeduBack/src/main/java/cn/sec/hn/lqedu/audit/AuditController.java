package cn.sec.hn.lqedu.audit;

import cn.sec.hn.lqedu.auth.ActorRole;
import cn.sec.hn.lqedu.auth.ActorUserId;
import cn.sec.hn.lqedu.auth.ActorResolver;
import cn.sec.hn.lqedu.auth.AuthorizationService;
import cn.sec.hn.lqedu.auth.RequireAuthenticated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.ResponseEntity;
import jakarta.servlet.http.HttpServletRequest;

import java.util.UUID;

@RestController
@RequestMapping("/api/admin/audit")
public class AuditController {
    private final AuditLogService auditLogService;
    private final AuthorizationService authorizationService;
    private final ActorResolver actorResolver;

    public AuditController(
            AuditLogService auditLogService,
            AuthorizationService authorizationService,
            ActorResolver actorResolver
    ) {
        this.auditLogService = auditLogService;
        this.authorizationService = authorizationService;
        this.actorResolver = actorResolver;
    }

    @GetMapping("/logs")
    @RequireAuthenticated
    public AuditLogPageResponse listLogs(
            @RequestParam(required = false) AuditEventType type,
            @RequestParam(name = "actorUserId", required = false) UUID requestedActorId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize,
            @ActorUserId UUID actorUserId,
            HttpServletRequest httpRequest
    ) {
        // 自助与 admin 面板共用本端点：非 admin 强制按本人过滤（legacy 无 actor 时原样透传）。
        UUID effectiveActorId = authorizationService.restrictActorFilter(
                actorUserId, actorResolver.hasRole(httpRequest, "admin"), requestedActorId);
        return auditLogService.list(type, effectiveActorId, q, page, pageSize);
    }

    @PostMapping("/events")
    @RequireAuthenticated
    public ResponseEntity<Void> recordEvent(
            @RequestBody AuditLogCreateRequest request,
            @ActorUserId UUID actorUserId,
            @ActorRole String actorRole,
            HttpServletRequest httpRequest
    ) {
        auditLogService.recordManualEvent(
                request.eventType(),
                actorUserId,
                actorRole,
                request.action(),
                request.target(),
                request.statusCode(),
                request.success(),
                request.detail(),
                httpRequest
        );
        return ResponseEntity.noContent().build();
    }
}
