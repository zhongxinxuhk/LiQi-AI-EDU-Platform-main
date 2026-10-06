package cn.sec.hn.lqedu.platformsetting;

import java.util.List;

/**
 * 平台设置键白名单（唯一事实来源）。
 *
 * <p>与 {@code PreferenceKey} 同构 —— 允许的键、值的类型、枚举取值空间三件事
 * 只在后端定义，前端不做任何「猜测」；分组的命名与迁移脚本
 * {@code V19__platform_settings.sql} 注释中的四组一一对应：
 * <ul>
 *   <li>{@code basic.*}        —— 基础设置</li>
 *   <li>{@code notification.*} —— 通知设置</li>
 *   <li>{@code security.*}     —— 安全设置</li>
 *   <li>{@code appearance.*}   —— 外观设置</li>
 * </ul>
 *
 * <p>「未配置」= 库中没有该行（读取侧回落空值），清除某项即删除该行，
 * 不存空值行 —— 与迁移注释中的约定一致。
 */
public enum PlatformSettingKey {

    /* ── 基础设置 ── */
    BASIC_PLATFORM_NAME("basic.platformName", PlatformSettingKind.STRING),
    BASIC_PLATFORM_URL("basic.platformUrl", PlatformSettingKind.STRING),
    BASIC_ADMIN_EMAIL("basic.adminEmail", PlatformSettingKind.STRING),
    BASIC_ICP_NUMBER("basic.icpNumber", PlatformSettingKind.STRING),

    /* ── 通知设置 ── */
    NOTIFICATION_EMAIL_ENABLED("notification.emailEnabled", PlatformSettingKind.BOOLEAN),
    NOTIFICATION_SMS_ENABLED("notification.smsEnabled", PlatformSettingKind.BOOLEAN),
    NOTIFICATION_SYSTEM_ENABLED("notification.systemEnabled", PlatformSettingKind.BOOLEAN),

    /* ── 安全设置 ── */
    SECURITY_SESSION_TIMEOUT_MINUTES("security.sessionTimeoutMinutes", PlatformSettingKind.INTEGER),
    SECURITY_MAX_LOGIN_ATTEMPTS("security.maxLoginAttempts", PlatformSettingKind.INTEGER),
    SECURITY_TWO_FACTOR_ENABLED("security.twoFactorEnabled", PlatformSettingKind.BOOLEAN),

    /* ── 外观设置 ── */
    APPEARANCE_DEFAULT_THEME("appearance.defaultTheme", PlatformSettingKind.ENUM, List.of("light", "dark", "system")),
    APPEARANCE_PRIMARY_COLOR("appearance.primaryColor", PlatformSettingKind.ENUM, List.of("purple", "violet", "fuchsia", "amber"));

    private final String key;
    private final PlatformSettingKind kind;
    private final List<String> allowedValues;

    PlatformSettingKey(String key, PlatformSettingKind kind) {
        this(key, kind, List.of());
    }

    PlatformSettingKey(String key, PlatformSettingKind kind, List<String> allowedValues) {
        this.key = key;
        this.kind = kind;
        this.allowedValues = List.copyOf(allowedValues);
    }

    /** 落库与接口传输使用的键名，形如 {@code basic.platformName}。 */
    public String key() {
        return key;
    }

    public PlatformSettingKind kind() {
        return kind;
    }

    /** 仅 {@link PlatformSettingKind#ENUM} 有值；其余类型返回空列表。 */
    public List<String> allowedValues() {
        return allowedValues;
    }
}
