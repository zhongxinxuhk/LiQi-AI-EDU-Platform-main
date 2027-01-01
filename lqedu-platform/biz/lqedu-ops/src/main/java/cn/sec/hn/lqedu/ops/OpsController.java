package cn.sec.hn.lqedu.ops;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 平台业务运营中后台 REST API（/api/ops/**，经 Gateway 统一路由与鉴权）。
 */
@RestController
@RequestMapping("/api/ops")
public class OpsController {

    private final OpsService ops;

    public OpsController(OpsService ops) {
        this.ops = ops;
    }

    // ==================== 运营驾驶舱 ====================

    @GetMapping("/overview")
    public Map<String, Object> overview() {
        return ops.overview();
    }

    // ==================== 机构租户运营与配额 ====================

    @GetMapping("/tenants")
    public List<Map<String, Object>> listTenants(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q
    ) {
        return ops.listTenants(status, q);
    }

    @PostMapping("/tenants")
    public Map<String, Object> createTenant(@RequestBody Map<String, Object> body) {
        return ops.createTenant(body);
    }

    @PutMapping("/tenants/{id}")
    public Map<String, Object> updateTenant(@PathVariable String id, @RequestBody Map<String, Object> body) {
        return ops.updateTenant(id, body);
    }

    @PostMapping("/tenants/{id}/status")
    public Map<String, Object> updateTenantStatus(
            @PathVariable String id,
            @RequestBody Map<String, Object> body
    ) {
        return ops.updateTenantStatus(id, body == null ? null : String.valueOf(body.getOrDefault("status", "")));
    }

    // ==================== 全端公告与通知 ====================

    @GetMapping("/announcements")
    public List<Map<String, Object>> listAnnouncements(@RequestParam(required = false) String status) {
        return ops.listAnnouncements(status);
    }

    @PostMapping("/announcements")
    public Map<String, Object> createAnnouncement(
            @RequestBody Map<String, Object> body,
            @RequestHeader(value = "X-LQEdu-Username", required = false) String username
    ) {
        return ops.createAnnouncement(body, username);
    }

    @PostMapping("/announcements/{id}/publish")
    public Map<String, Object> publishAnnouncement(@PathVariable String id) {
        return ops.publishAnnouncement(id);
    }

    @PostMapping("/announcements/{id}/archive")
    public Map<String, Object> archiveAnnouncement(@PathVariable String id) {
        return ops.archiveAnnouncement(id);
    }

    @GetMapping("/public/announcements")
    public List<Map<String, Object>> listPublicAnnouncements(
            @RequestHeader(value = "X-LQEdu-User-Id", required = false) String userId,
            @RequestHeader(value = "X-LQEdu-Role", required = false) String role,
            @RequestParam(required = false) String orgCode
    ) {
        return ops.listPublicAnnouncements(userId, role, orgCode);
    }

    @PostMapping("/public/announcements/{id}/read")
    public Map<String, Object> markRead(
            @PathVariable String id,
            @RequestHeader(value = "X-LQEdu-User-Id", required = false) String userId
    ) {
        return ops.markAnnouncementRead(id, userId);
    }

    // ==================== 客服工单中心 ====================

    @GetMapping("/tickets")
    public List<Map<String, Object>> listTickets(@RequestParam(required = false) String status) {
        return ops.listTickets(status, null);
    }

    @GetMapping("/tickets/mine")
    public List<Map<String, Object>> myTickets(
            @RequestHeader(value = "X-LQEdu-User-Id", required = false) String userId,
            @RequestParam(required = false) String status
    ) {
        return ops.listTickets(status, userId);
    }

    @PostMapping("/tickets")
    public Map<String, Object> createTicket(
            @RequestBody Map<String, Object> body,
            @RequestHeader(value = "X-LQEdu-User-Id", required = false) String userId,
            @RequestHeader(value = "X-LQEdu-Username", required = false) String username
    ) {
        return ops.createTicket(body, userId, username);
    }

    @GetMapping("/tickets/{id}")
    public Map<String, Object> getTicket(@PathVariable String id) {
        return ops.getTicketDetail(id);
    }

    @PostMapping("/tickets/{id}/reply")
    public Map<String, Object> replyTicket(
            @PathVariable String id,
            @RequestBody Map<String, Object> body,
            @RequestHeader(value = "X-LQEdu-Username", required = false) String username,
            @RequestHeader(value = "X-LQEdu-Role", required = false) String role
    ) {
        String content = body == null ? null : String.valueOf(body.getOrDefault("content", ""));
        return ops.replyTicket(id, content, username, role);
    }

    @PostMapping("/tickets/{id}/status")
    public Map<String, Object> updateTicketStatus(
            @PathVariable String id,
            @RequestBody Map<String, Object> body
    ) {
        String status = body == null ? null : String.valueOf(body.getOrDefault("status", ""));
        String assignee = body == null || body.get("assigneeName") == null ? null : String.valueOf(body.get("assigneeName"));
        String note = body == null || body.get("resolutionNote") == null ? null : String.valueOf(body.get("resolutionNote"));
        return ops.updateTicketStatus(id, status, assignee, note);
    }

    // ==================== 教学内容审核与精选运营 ====================

    @GetMapping("/reviews")
    public List<Map<String, Object>> listReviews(@RequestParam(required = false) String status) {
        return ops.listReviews(status);
    }

    @PostMapping("/reviews")
    public Map<String, Object> submitReview(
            @RequestBody Map<String, Object> body,
            @RequestHeader(value = "X-LQEdu-Username", required = false) String username
    ) {
        return ops.submitReview(body, username);
    }

    @PostMapping("/reviews/{id}/approve")
    public Map<String, Object> approveReview(
            @PathVariable String id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "X-LQEdu-Username", required = false) String username
    ) {
        String comment = body == null || body.get("comment") == null ? null : String.valueOf(body.get("comment"));
        Boolean featured = body != null && Boolean.TRUE.equals(body.get("featured"));
        return ops.decideReview(id, "APPROVE", username, comment, featured);
    }

    @PostMapping("/reviews/{id}/reject")
    public Map<String, Object> rejectReview(
            @PathVariable String id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "X-LQEdu-Username", required = false) String username
    ) {
        String comment = body == null || body.get("comment") == null ? null : String.valueOf(body.get("comment"));
        return ops.decideReview(id, "REJECT", username, comment, false);
    }

    @PostMapping("/reviews/{id}/feature")
    public Map<String, Object> toggleFeature(
            @PathVariable String id,
            @RequestBody Map<String, Object> body
    ) {
        boolean featured = body != null && Boolean.TRUE.equals(body.get("featured"));
        return ops.toggleFeatured(id, featured);
    }

    // ==================== 用户偏好设置（跨设备同步） ====================

    @GetMapping("/preferences/me")
    public Map<String, String> myPreferences(
            @RequestHeader(value = "X-LQEdu-User-Id", required = false) String userId
    ) {
        return ops.getUserPreferences(userId);
    }

    @PutMapping("/preferences/me/{prefKey}")
    public Map<String, Object> saveMyPreference(
            @PathVariable String prefKey,
            @RequestBody Map<String, Object> body,
            @RequestHeader(value = "X-LQEdu-User-Id", required = false) String userId
    ) {
        String value = body == null || body.get("value") == null ? "{}" : String.valueOf(body.get("value"));
        return ops.saveUserPreference(userId, prefKey, value);
    }
}
