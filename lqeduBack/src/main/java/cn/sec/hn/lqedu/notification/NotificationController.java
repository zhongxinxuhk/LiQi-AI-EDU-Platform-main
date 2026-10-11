package cn.sec.hn.lqedu.notification;

import cn.sec.hn.lqedu.auth.ActorResolver;
import cn.sec.hn.lqedu.auth.ActorUserId;
import cn.sec.hn.lqedu.auth.RequireAnyRole;
import cn.sec.hn.lqedu.auth.RequireSelfOrAdmin;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin")
public class NotificationController {
    private final NotificationService service;
    private final ActorResolver actorResolver;

    public NotificationController(NotificationService service, ActorResolver actorResolver) {
        this.service = service;
        this.actorResolver = actorResolver;
    }

    @PostMapping("/notifications")
    @RequireAnyRole("teacher")
    public Map<String, Object> sendNotification(
            @RequestBody NotificationSendRequest request,
            @ActorUserId UUID senderId,
            HttpServletRequest httpRequest
    ) {
        // 是否教师：令牌按角色集合判定、旧头按单值等值（改造前口径）—— 见 ActorResolver#hasRole。
        int sent = service.sendNotification(senderId, request, actorResolver.hasRole(httpRequest, "teacher"));
        return Map.of("sentCount", sent);
    }

    /* ── 学生维度 ── */

    @GetMapping("/students/{studentId}/notifications")
    @RequireSelfOrAdmin("studentId")
    public NotificationPageResponse listForStudent(
            @PathVariable UUID studentId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize
    ) {
        return service.listForStudent(studentId, page, pageSize);
    }

    @GetMapping("/students/{studentId}/notifications/unread-count")
    @RequireSelfOrAdmin("studentId")
    public Map<String, Long> unreadCount(@PathVariable UUID studentId) {
        return Map.of("count", service.unreadCount(studentId));
    }

    @GetMapping("/students/{studentId}/notifications/{notificationId}")
    @RequireSelfOrAdmin("studentId")
    public NotificationResponse getForStudent(
            @PathVariable UUID studentId, @PathVariable UUID notificationId) {
        return service.getForStudent(studentId, notificationId);
    }

    @PostMapping("/students/{studentId}/notifications/{notificationId}/read")
    @RequireSelfOrAdmin("studentId")
    public NotificationResponse markRead(
            @PathVariable UUID studentId, @PathVariable UUID notificationId) {
        return service.markRead(studentId, notificationId);
    }

    @PostMapping("/students/{studentId}/notifications/read-all")
    @RequireSelfOrAdmin("studentId")
    public Map<String, Long> markAllRead(@PathVariable UUID studentId) {
        return Map.of("marked", service.markAllRead(studentId));
    }
}
