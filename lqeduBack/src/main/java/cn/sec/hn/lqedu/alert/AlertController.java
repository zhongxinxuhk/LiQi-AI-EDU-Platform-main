package cn.sec.hn.lqedu.alert;

import cn.sec.hn.lqedu.auth.ActorUserId;
import cn.sec.hn.lqedu.auth.RequireAnyRole;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * 告警中心接口（管理端，第 5 期）。
 *
 * <p>鉴权沿用现有约定：后端不直接解析会话，由前端 BFF 层统一施加
 * {@code requireRole("admin")} 校验。actor 身份经 {@link ActorUserId} 注入
 * （P0-2 子束 2 起：dual / bearer 取令牌，legacy 退回旧头，见
 * {@code cn.sec.hn.lqedu.auth.ActorResolver}）。
 */
@RestController
@RequestMapping("/api/admin/alerts")
@RequireAnyRole("admin")
public class AlertController {
    private final AlertService service;

    public AlertController(AlertService service) {
        this.service = service;
    }

    @GetMapping
    public AlertPageResponse list(
            @RequestParam(required = false) AlertSeverity severity,
            @RequestParam(required = false) AlertStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize
    ) {
        return service.list(severity, status, q, page, pageSize);
    }

    @GetMapping("/summary")
    public AlertSummaryResponse summary() {
        return service.summary();
    }

    @PostMapping("/{alertId}/acknowledge")
    public AlertResponse acknowledge(
            @PathVariable UUID alertId,
            @ActorUserId UUID actorId
    ) {
        return service.acknowledge(actorId, alertId);
    }
}
