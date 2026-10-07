package cn.sec.hn.lqedu.auth;

/**
 * 单设备登录冲突响应体（409）。
 *
 * <p>只回结构与事实（谁占着、什么时候），文案由前端 BFF 按 i18n 生成 ——
 * 避免把面向用户的措辞固化在后端。
 */
public record SessionGuardConflictResponse(String code, String deviceLabel, String lastSeenAt) {
}