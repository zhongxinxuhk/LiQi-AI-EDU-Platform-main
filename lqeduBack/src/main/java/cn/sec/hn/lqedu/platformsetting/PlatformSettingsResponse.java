package cn.sec.hn.lqedu.platformsetting;

import java.util.List;

/**
 * 平台设置读取 / 保存后的完整视图（管理端 {@code /api/admin/platform-settings}）。
 *
 * <p>读取口径均为前端可直接渲染的值，缺省（未配置）分别为：文本空串、
 * 开关 false、数值与枚举 null —— 前端不写死任何初始状态。
 *
 * <p>{@code configured}：迁移后从未保存过任何一项时为 false。
 *
 * <p>{@code notIntegrated} 与偏好 / 看板接口同构：明确声明「已持久化、但下游
 * 尚未读取执行」的能力，由前端原样渲染「未接入」标注，禁止把「已保存」
 * 冒充成「已生效」。
 */
public record PlatformSettingsResponse(
        boolean configured,
        BasicSettings basic,
        NotificationSettings notifications,
        SecuritySettings security,
        AppearanceSettings appearance,
        List<String> notIntegrated
) {
    public record BasicSettings(
            String platformName,
            String platformUrl,
            String adminEmail,
            String icpNumber
    ) {
    }

    public record NotificationSettings(
            boolean emailEnabled,
            boolean smsEnabled,
            boolean systemEnabled
    ) {
    }

    public record SecuritySettings(
            Integer sessionTimeoutMinutes,
            Integer maxLoginAttempts,
            boolean twoFactorEnabled
    ) {
    }

    public record AppearanceSettings(
            String defaultTheme,
            String primaryColor
    ) {
    }
}
