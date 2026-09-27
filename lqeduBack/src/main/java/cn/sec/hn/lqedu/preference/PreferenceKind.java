package cn.sec.hn.lqedu.preference;

/**
 * 偏好值类型。
 *
 * <p>偏好值统一以 JSONB 落库，但对外的取值空间受后端白名单强约束：
 * 目前只允许「布尔开关」与「枚举字符串」两类，避免把 {@code app_user_preference}
 * 变成任意键值的杂物箱（键失控会让库层失去可审计性）。
 */
public enum PreferenceKind {
    /** 布尔开关，JSON 里就是 true / false。 */
    BOOLEAN,
    /** 枚举字符串，取值必须落在 {@link PreferenceKey#allowedValues()} 内。 */
    ENUM
}
