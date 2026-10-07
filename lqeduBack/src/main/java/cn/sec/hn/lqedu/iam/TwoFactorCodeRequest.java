package cn.sec.hn.lqedu.iam;

/** 两步验证验证码请求体（确认启用 / 关闭均用）。 */
public record TwoFactorCodeRequest(String code) {
}