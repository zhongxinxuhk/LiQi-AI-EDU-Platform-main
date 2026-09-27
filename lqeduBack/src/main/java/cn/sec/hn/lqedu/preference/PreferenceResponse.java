package cn.sec.hn.lqedu.preference;

import java.util.List;
import java.util.Map;

/**
 * 学生偏好读取响应。
 *
 * <p>{@code preferences} 一定包含 {@link PreferenceKey} 的全量键（缺省项用后端默认值补齐），
 * 前端直接把它当成完整状态渲染，不必自己维护一份「初始值」。
 *
 * <p>{@code notIntegrated} 与第 1 期看板接口同构：明确声明「只记录用户意愿、
 * 但下游通道尚未接入」的能力，由前端渲染「未接入」标注，禁止用假数据冒充已生效。
 *
 * @param preferences 键 → 值（Boolean 或 String），顺序与 {@link PreferenceKey} 声明一致
 * @param notIntegrated 本模块涉及但尚无数据源 / 下发通道的能力说明
 */
public record PreferenceResponse(
        Map<String, Object> preferences,
        List<String> notIntegrated
) {
}
