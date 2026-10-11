package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.auth.RequireSelfOrAdmin;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * 两步验证自服务接口（BFF 用管理端凭据调用，studentId 由前端 BFF 用会话身份填充）。
 *
 * <p>挂在 {@code /api/admin/iam/users/{id}/two-factor} 下，与 freeze / reset-password
 * 等既有用户子资源同构；前端侧对外的路径是 {@code /api/auth/me/two-factor/**}，
 * 由 BFF 注入当前会话 userId —— 学生无法通过改 URL 操作他人账号。
 */
@RestController
@RequestMapping("/api/admin/iam/users")
@RequireSelfOrAdmin("userId")
public class TwoFactorController {

    private final TwoFactorService service;

    public TwoFactorController(TwoFactorService service) {
        this.service = service;
    }

    @GetMapping("/{userId}/two-factor")
    public TwoFactorStatusResponse status(@PathVariable UUID userId) {
        return service.status(userId);
    }

    @PostMapping("/{userId}/two-factor/enroll")
    public TwoFactorEnrollResponse enroll(@PathVariable UUID userId) {
        return service.enroll(userId);
    }

    @PostMapping("/{userId}/two-factor/confirm")
    public TwoFactorConfirmResponse confirm(
            @PathVariable UUID userId,
            @RequestBody(required = false) TwoFactorCodeRequest request) {
        return service.confirm(userId, request == null ? null : request.code());
    }

    @PostMapping("/{userId}/two-factor/disable")
    public ResponseEntity<Void> disable(
            @PathVariable UUID userId,
            @RequestBody(required = false) TwoFactorCodeRequest request) {
        service.disable(userId, request == null ? null : request.code());
        return ResponseEntity.noContent().build();
    }
}
