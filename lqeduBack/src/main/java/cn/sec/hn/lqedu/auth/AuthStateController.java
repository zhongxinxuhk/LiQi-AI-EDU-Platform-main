package cn.sec.hn.lqedu.auth;

import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.auth.ServiceEndpoint;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 登录会话状态接口（P1-12，仅由前端 BFF 调用）。
 *
 * <p>P0-2 子束 3 起标记为 {@link ServiceEndpoint}（登录前系统端点）：这些调用发生在建立用户会话
 * 之前，bearer 模式下保留服务账号（Basic）访问，且是 Basic 在 bearer 下的唯一可达面。
 * SM2 解密与 i18n 文案仍在 Next BFF，本接口只负责「挑战 / 单设备占用」这两类状态的共享读写。
 */
@RestController
@RequestMapping("/api/admin/auth")
@ServiceEndpoint
public class AuthStateController {

    private final AuthSessionStateService service;

    public AuthStateController(AuthSessionStateService service) {
        this.service = service;
    }

    /** 登记挑战（challengeId / nonce / 有效期由 BFF 生成，这里做共享存储与防御性校验）。 */
    @PostMapping("/challenges")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void createChallenge(@RequestBody(required = false) AuthChallengeCreateRequest request) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少请求体。");
        }
        service.createChallenge(request.challengeId(), request.nonce(), request.role(), request.expiresAt());
    }

    /** 消费挑战：一次性；未命中（不存在 / 已过期）→ 404，由 BFF 映射为「挑战已过期」。 */
    @PostMapping("/challenges/{challengeId}/consume")
    public ConsumedChallengeResponse consumeChallenge(@PathVariable String challengeId) {
        return service.consumeChallenge(challengeId)
                .map(row -> new ConsumedChallengeResponse(row.nonce(), row.role()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "挑战不存在或已过期。"));
    }

    /** 单设备登录守卫：放行 → 200 {"ok":true}；冲突 → 409（结构见 SessionGuardConflictResponse）。 */
    @PostMapping("/session-guard")
    public ResponseEntity<Object> guardSingleDevice(@RequestBody(required = false) SessionGuardRequest request) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少请求体。");
        }
        AuthSessionStateService.SessionGuardOutcome outcome = service.guardSingleDevice(
                request.username(),
                request.role(),
                request.deviceId(),
                request.deviceLabel(),
                request.replaceExisting());
        if (outcome.allowed()) {
            return ResponseEntity.ok(Map.of("ok", true));
        }
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new SessionGuardConflictResponse(
                "SESSION_CONFLICT",
                outcome.deviceLabel(),
                outcome.lastSeenAt().toInstant().toString()));
    }
}
