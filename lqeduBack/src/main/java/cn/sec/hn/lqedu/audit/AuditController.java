package cn.sec.hn.lqedu.audit;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.ResponseEntity;
import jakarta.servlet.http.HttpServletRequest;

import java.util.UUID;

@RestController
@RequestMapping("/api/admin/audit")
public class AuditController {
    private final AuditLogService auditLogService;

    public AuditController(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    @GetMapping("/logs")
    public AuditLogPageResponse listLogs(
            @RequestParam(required = false) AuditEventType type,
            @RequestParam(required = false) UUID actorUserId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize
    ) {
        return auditLogService.list(type, actorUserId, q, page, pageSize);
    }

    @PostMapping("/events")
    public ResponseEntity<Void> recordEvent(
            @RequestBody AuditLogCreateRequest request,
            @RequestHeader(name = "X-LQEDU-Actor-User-Id", required = false) UUID actorUserId,
            @RequestHeader(name = "X-LQEDU-Actor-Role", required = false) String actorRole,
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
