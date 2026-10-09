package cn.sec.hn.lqedu.auth;

import java.util.Locale;

/**
 * 后端身份模式（P0-2 子束 1）。
 *
 * <ul>
 *   <li>{@code legacy}（默认，= 改造前现状）：单超管 Basic + 信任 {@code X-LQEDU-Actor-*}；
 *       令牌能力整体休眠（登录不签发、过滤器不验签）；</li>
 *   <li>{@code dual}：用户令牌与旧路径都接受；令牌优先（带有效令牌的请求从令牌取 actor）；</li>
 *   <li>{@code bearer}：仅令牌；Basic 关闭（单超管凭据不可再登录业务路径）、旧头不再被信任。</li>
 * </ul>
 *
 * <p>灰度推进与回退都只动 {@code lqedu.auth.mode} 一处配置（见立项报告 §四）。
 */
public enum AuthMode {
    legacy,
    dual,
    bearer;

    public static AuthMode from(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty()) {
            return legacy;
        }
        return switch (value) {
            case "legacy" -> legacy;
            case "dual" -> dual;
            case "bearer" -> bearer;
            default -> throw new IllegalArgumentException(
                    "未知的 lqedu.auth.mode：" + raw + "（可选：legacy / dual / bearer）。");
        };
    }
}
