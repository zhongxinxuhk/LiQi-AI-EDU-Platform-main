package cn.sec.hn.lqedu.audit;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import jakarta.servlet.http.HttpServletRequest;

import java.nio.charset.StandardCharsets;
import java.util.Map;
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
            @RequestParam(required = false) UUID organizationId,
            @RequestHeader(name = "X-LQEdu-Org-Id", required = false) UUID headerOrgId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize
    ) {
        UUID effectiveOrgId = organizationId != null ? organizationId : headerOrgId;
        return effectiveOrgId == null
                ? auditLogService.list(type, actorUserId, q, page, pageSize)
                : auditLogService.list(type, actorUserId, effectiveOrgId, q, page, pageSize);
    }

    @GetMapping("/stats")
    public Map<String, Object> stats(
            @RequestParam(required = false) UUID organizationId,
            @RequestHeader(name = "X-LQEdu-Org-Id", required = false) UUID headerOrgId,
            @RequestParam(defaultValue = "500") int sampleSize
    ) {
        UUID effectiveOrgId = organizationId != null ? organizationId : headerOrgId;
        return effectiveOrgId == null
                ? auditLogService.summarize(sampleSize)
                : auditLogService.summarize(effectiveOrgId, sampleSize);
    }

    @GetMapping(value = "/logs/export", produces = "text/csv;charset=UTF-8")
    public ResponseEntity<byte[]> exportCsv(
            @RequestParam(required = false) AuditEventType type,
            @RequestParam(required = false) UUID actorUserId,
            @RequestParam(required = false) UUID organizationId,
            @RequestHeader(name = "X-LQEdu-Org-Id", required = false) UUID headerOrgId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "500") int limit
    ) {
        UUID effectiveOrgId = organizationId != null ? organizationId : headerOrgId;
        String csv = effectiveOrgId == null
                ? auditLogService.exportCsv(type, actorUserId, q, limit)
                : auditLogService.exportCsv(type, actorUserId, effectiveOrgId, q, limit);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"lqedu-audit-logs.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv.getBytes(StandardCharsets.UTF_8));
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
