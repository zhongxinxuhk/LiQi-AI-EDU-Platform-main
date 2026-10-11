package cn.sec.hn.lqedu.auth;

import java.util.Locale;

/**
 * 后端身份模式（P0-2）。子束 4「退场与固化」后仅剩终态 {@code bearer}。
 *
 * <p>历史档位 {@code legacy}（单超管 Basic + 信任 {@code X-LQEDU-Actor-*}）与
 * {@code dual}（令牌与旧头并行）已随子束 4 删除：旧头零读点，Basic 只保留
 * 登录前系统端点（{@code /api/admin/auth/**}）一条可达面。配置写入这两个值
 * （或任何未知值）都视为部署错误，<b>启动即失败</b>而不降级运行 ——
 * 回退方式只有一个：回滚发布版本（见立项报告 §六）。
 */
public enum AuthMode {
    bearer;

    public static AuthMode from(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty() || "bearer".equals(value)) {
            return bearer;
        }
        if ("legacy".equals(value) || "dual".equals(value)) {
            throw new IllegalStateException("lqedu.auth.mode=" + raw
                    + " 已随 P0-2 子束 4 退场（终态仅 bearer）；回退请回滚发布版本。");
        }
        throw new IllegalArgumentException(
                "未知的 lqedu.auth.mode：" + raw + "（终态仅支持 bearer）。");
    }
}
