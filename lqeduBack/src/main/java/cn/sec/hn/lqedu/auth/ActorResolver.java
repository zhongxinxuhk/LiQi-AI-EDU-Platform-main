package cn.sec.hn.lqedu.auth;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/**
 * 请求 actor 的唯一解析入口（P0-2 子束 2「信任切换」）。
 *
 * <p>解析顺序由 {@code lqedu.auth.mode} 决定：
 * <ul>
 *   <li>Bearer 令牌验签通过（{@link ActorContext} 非空）→ <b>一律用令牌 actor</b>，
 *       旧头 {@code X-LQEDU-Actor-*} 连读都不读（dual / bearer）；</li>
 *   <li>无令牌（旧路径请求）：{@code legacy} / {@code dual} 退回读旧头 —— 与改造前逐字一致；
 *       {@code bearer} 直接视为「无 actor」—— 旧头在该模式下不是兼容，而是伪造来源。</li>
 * </ul>
 *
 * <p>本类是全仓**唯一**允许读 {@code X-LQEDU-Actor-*} 的位置（子束 2 验收：bearer 下旧头无读路径，
 * 由 {@code ActorHeaderReadPathTest} 的源码扫描钉死）。Controller / 审计拦截器一律通过
 * {@link ActorUserId} / {@link ActorRole} 参数注解取 actor，不得再自行读头。
 *
 * <p>已知边界（有意为之，见台账 §5.1.4-45）：旧头 userId 不是合法 UUID 时返回「无 actor」，
 * 不再像改造前那样在 Controller 参数注入处 400 —— 与审计拦截器「非法即无」的既有口径统一，
 * 且 BFF 发出的头永远是合法 UUID 或缺失。
 */
@Component
public class ActorResolver {

    /** 旧身份头（仅 legacy / dual 的过渡路径读取；子束 4 随 Basic 退场一并删除）。 */
    private static final String USER_ID_HEADER = "X-LQEDU-Actor-User-Id";
    private static final String ROLE_HEADER = "X-LQEDU-Actor-Role";

    private final AuthMode mode;

    public ActorResolver(@Value("${lqedu.auth.mode:legacy}") String rawMode) {
        this.mode = AuthMode.from(rawMode);
    }

    /** 当前请求 actor 的用户 id；无凭据 / 非法头 → 空。 */
    public Optional<UUID> userId(HttpServletRequest request) {
        ActorContext.Actor actor = ActorContext.current();
        if (actor != null) {
            return Optional.of(actor.userId());
        }
        if (mode == AuthMode.bearer) {
            return Optional.empty();
        }
        String header = request == null ? null : request.getHeader(USER_ID_HEADER);
        if (header == null || header.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(header.trim()));
        } catch (IllegalArgumentException ignored) {
            return Optional.empty();
        }
    }

    /**
     * 当前请求 actor 的「单值角色」（审计与兼容位）。
     *
     * <p>令牌含用户的<b>全部</b>角色（不含「当前激活角色」），这里取第一个；需要判断
     * 「是否具备某角色」请用 {@link #hasRole}，不要拿本方法的返回值做等值判断。
     */
    public Optional<String> role(HttpServletRequest request) {
        ActorContext.Actor actor = ActorContext.current();
        if (actor != null) {
            return actor.roles().stream()
                    .filter(role -> role != null && !role.isBlank())
                    .findFirst();
        }
        if (mode == AuthMode.bearer) {
            return Optional.empty();
        }
        return Optional.ofNullable(request == null ? null : request.getHeader(ROLE_HEADER));
    }

    /** 是否具备某角色：令牌按角色集合判定；旧头路径按单值等值（不区分大小写，与改造前一致）。 */
    public boolean hasRole(HttpServletRequest request, String role) {
        ActorContext.Actor actor = ActorContext.current();
        if (actor != null) {
            return actor.roles().stream()
                    .anyMatch(candidate -> candidate != null && candidate.equalsIgnoreCase(role));
        }
        if (mode == AuthMode.bearer) {
            return false;
        }
        String header = request == null ? null : request.getHeader(ROLE_HEADER);
        return header != null && header.equalsIgnoreCase(role);
    }
}
