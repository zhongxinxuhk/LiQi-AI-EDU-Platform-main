package cn.sec.hn.lqedu.auth;

/** 单设备登录守卫的请求体（P1-12，由前端 BFF 调用）。 */
public record SessionGuardRequest(
        String username,
        String role,
        String deviceId,
        String deviceLabel,
        boolean replaceExisting) {
}