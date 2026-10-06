package cn.sec.hn.lqedu.platformsetting;

/**
 * 平台设置值类型（{@link PlatformSettingKey} 的声明类型）。
 *
 * <p>与用户偏好的 {@code PreferenceKind} 同构：写入按类型校验、读取按类型归一化，
 * 保证库里的值空间永远可枚举；未知形状（人工改库 / 脏数据）在读取侧回落
 * 「未配置」口径而不是抛错，避免一条坏数据打崩整页。
 */
public enum PlatformSettingKind {
    /** 自由文本（平台名称 / 地址 / 邮箱 / 备案号），长度与格式由服务层按键校验。 */
    STRING,
    /** 布尔开关。 */
    BOOLEAN,
    /** 整数（分钟 / 次数），范围由服务层按键校验。 */
    INTEGER,
    /** 受白名单约束的枚举字符串。 */
    ENUM
}
