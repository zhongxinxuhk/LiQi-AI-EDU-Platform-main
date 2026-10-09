package cn.sec.hn.lqedu.auth;

import cn.sec.hn.lqedu.iam.ApiErrorResponse;
import cn.sec.hn.lqedu.iam.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 令牌续期端点（P0-2 子束 1）。
 *
 * <p>BFF 在 access 过期（401 {@code TOKEN_EXPIRED}）时用 refresh 换新令牌对；
 * 端点本身在 {@code /api/auth/**}（permitAll）之下 —— 认证凭据就是请求体里的 refresh 令牌。
 * deviceId 与令牌签发时绑定的一致才放行（绑定为空则跳过 —— BFF 尚未上送设备号的过渡期）。
 */
@RestController
@RequestMapping("/api/auth")
public class AuthTokenController {

    public record RefreshTokenRequest(String refreshToken, String deviceId) {
    }

    private final AuthTokenService tokenService;

    public AuthTokenController(AuthTokenService tokenService) {
        this.tokenService = tokenService;
    }

    @PostMapping("/token/refresh")
    public AuthTokenPair refresh(@RequestBody(required = false) RefreshTokenRequest request) {
        if (!tokenService.enabled()) {
            // legacy：令牌能力整体休眠（也没有任何有效令牌可换），显式 501 而不是伪装成 404。
            throw new ApiException(HttpStatus.NOT_IMPLEMENTED, "AUTH_MODE_LEGACY",
                    "当前未启用令牌模式（lqedu.auth.mode=legacy）。");
        }
        String refreshToken = clean(request == null ? null : request.refreshToken());
        if (refreshToken == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少 refreshToken。");
        }
        AuthTokenClaims claims = tokenService.verify(refreshToken);
        if (claims.type() != AuthTokenType.refresh) {
            throw new AuthTokenException(AuthTokenException.Reason.INVALID, "刷新令牌类型不合法。");
        }
        String presentedDeviceId = clean(request.deviceId());
        if (claims.deviceId() != null && !claims.deviceId().equals(presentedDeviceId)) {
            throw new AuthTokenException(AuthTokenException.Reason.INVALID, "设备不匹配，请重新登录。");
        }
        return tokenService.issuePair(claims.userId(), claims.username(), claims.roles(), claims.deviceId());
    }

    /** 令牌错误按 401 + 机器码返回（结构与全局 {@link ApiErrorResponse} 一致）。 */
    @ExceptionHandler(AuthTokenException.class)
    public ResponseEntity<ApiErrorResponse> handleTokenException(AuthTokenException exception) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ApiErrorResponse(exception.getMessage(), exception.code()));
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
