package cn.sec.hn.lqedu.auth;

import java.util.Locale;

/** 令牌用途：{@code access} 访问业务端点，{@code refresh} 仅用于换新令牌对。 */
public enum AuthTokenType {
    access,
    refresh;

    /** 解析失败返回 {@code null}（由调用方决定如何拒绝）。 */
    public static AuthTokenType parse(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "access" -> access;
            case "refresh" -> refresh;
            default -> null;
        };
    }
}
