package cn.sec.hn.lqedu.preference;

import java.util.Map;

/**
 * 学生偏好写入请求（部分合并语义）。
 *
 * <p>用 {@code Map<String, Object>} 而不是强类型 DTO，是为了让白名单校验
 * 能在 Service 里统一做「未知键 → 400、类型不符 → 400」，且新增偏好键时
 * 不必再改一个 DTO —— 白名单本身就是契约。
 *
 * <p>Jackson 会把 JSON 的 {@code true} 绑定为 {@link Boolean}、
 * {@code "SCHOOL"} 绑定为 {@link String}，因此值类型是可信的；
 * 数字 / 对象 / 数组会在校验阶段被拒绝。
 *
 * @param preferences 只需携带本次改动的键；未出现的键保持原值
 */
public record PreferenceUpdateRequest(
        Map<String, Object> preferences
) {
}
