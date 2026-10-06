package cn.sec.hn.lqedu.platformsetting;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 平台设置保存请求：一次提交四组全量配置（管理页只有一个「保存设置」按钮）。
 *
 * <p>组不可缺省（缺组 400，避免前端漏传整组被静默清空）；组内字段可空，
 * null 表示「清除该项」（回到未配置），空串按清除处理。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PlatformSettingsRequest(
        BasicPayload basic,
        NotificationPayload notifications,
        SecurityPayload security,
        AppearancePayload appearance
) {
    public record BasicPayload(
            String platformName,
            String platformUrl,
            String adminEmail,
            String icpNumber
    ) {
    }

    public record NotificationPayload(
            Boolean emailEnabled,
            Boolean smsEnabled,
            Boolean systemEnabled
    ) {
    }

    public record SecurityPayload(
            Integer sessionTimeoutMinutes,
            Integer maxLoginAttempts,
            Boolean twoFactorEnabled
    ) {
    }

    public record AppearancePayload(
            String defaultTheme,
            String primaryColor
    ) {
    }
}
