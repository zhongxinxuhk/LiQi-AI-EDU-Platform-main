package cn.sec.hn.lqedu.auth;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/**
 * 请求 actor 的唯一解析入口（P0-2 子束 2 起统一；子束 4 起只认令牌）。
 *
 * <p>actor 只来自 {@link ActorContext}（{@link AuthTokenFilter} 验签令牌后写入）。
 * 旧身份头 {@code X-LQEDU-Actor-*} 已随子束 4 删除 —— 本类（连同全仓主源码）不再持有
 * 其字符串字面量，由 {@code ActorHeaderReadPathTest} 的源码扫描钉死为「零读点」。
 *
 * <p>Controller / 审计拦截器一律通过 {@link ActorUserId} / {@link ActorRole} 参数注解
 * 或本类取 actor，不得自行读任何请求头。请求对象参数保留仅为调用方签名稳定。
 */
@Component
public class ActorResolver {

    /** 当前请求 actor 的用户 id；未认证（无令牌）→ 空。 */
    public Optional<UUID> userId(HttpServletRequest request) {
        ActorContext.Actor actor = ActorContext.current();
        return actor == null ? Optional.empty() : Optional.of(actor.userId());
    }

    /**
     * 当前请求 actor 的「单值角色」（审计与兼容位）。
     *
     * <p>令牌含用户的<b>全部</b>角色（不含「当前激活角色」），这里取第一个；需要判断
     * 「是否具备某角色」请用 {@link #hasRole}，不要拿本方法的返回值做等值判断。
     */
    public Optional<String> role(HttpServletRequest request) {
        ActorContext.Actor actor = ActorContext.current();
        if (actor == null) {
            return Optional.empty();
        }
        return actor.roles().stream()
                .filter(role -> role != null && !role.isBlank())
                .findFirst();
    }

    /** 是否具备某角色：按令牌角色集合判定（不区分大小写）。 */
    public boolean hasRole(HttpServletRequest request, String role) {
        ActorContext.Actor actor = ActorContext.current();
        return actor != null && actor.roles().stream()
                .anyMatch(candidate -> candidate != null && candidate.equalsIgnoreCase(role));
    }
}
