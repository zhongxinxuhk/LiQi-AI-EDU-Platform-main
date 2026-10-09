package cn.sec.hn.lqedu.auth;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 请求级 actor 上下文（P0-2 子束 1 基建，子束 2 起被 Controller / 审计消费）。
 *
 * <p>由 {@link AuthTokenFilter} 在验签成功后写入、请求结束后清除；legacy 模式下恒为空
 * （业务保持读旧头 / 路径参数，直到子束 2 迁移）。新代码只应通过本类取身份，不得再读
 * {@code X-LQEDU-Actor-*}。
 */
public final class ActorContext {

    /** @param fromToken 是否来自服务端验签的令牌（legacy 旧路径为 false，但本版尚不写入）。 */
    public record Actor(
            UUID userId,
            String username,
            List<String> roles,
            String deviceId,
            boolean fromToken
    ) {
    }

    private static final ThreadLocal<Actor> CURRENT = new ThreadLocal<>();

    private ActorContext() {
    }

    static void set(Actor actor) {
        CURRENT.set(actor);
    }

    static void clear() {
        CURRENT.remove();
    }

    /** 当前请求的 actor；legacy / 未认证请求返回 {@code null}。 */
    public static Actor current() {
        return CURRENT.get();
    }

    public static Optional<Actor> maybeCurrent() {
        return Optional.ofNullable(CURRENT.get());
    }
}
