package cn.sec.hn.lqedu.auth;

/**
 * 令牌不可用（签名 / 结构 / 过期 / 用途不符）。
 *
 * <p>{@link Reason} 经 {@link #code()} 暴露为机器码（{@code TOKEN_EXPIRED} /
 * {@code TOKEN_INVALID}），供 BFF 做分支（过期 → 走续期；无效 → 走重新登录），
 * 判据必须是机器码而不是提示文案。
 */
public class AuthTokenException extends RuntimeException {

    public enum Reason {
        EXPIRED,
        INVALID
    }

    private final Reason reason;

    public AuthTokenException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }

    public String code() {
        return "TOKEN_" + reason.name();
    }
}
