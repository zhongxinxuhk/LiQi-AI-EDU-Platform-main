package cn.sec.hn.lqedu.iam;

/**
 * 两步验证登记响应：密钥与 otpauth 链接仅在本次登记阶段回显一次。
 *
 * @param secret       Base32 密钥（供手动录入认证器）
 * @param otpauthUri   标准 otpauth:// 链接（供二维码展示）
 * @param issuer       认证器展示的发行方
 * @param accountName  认证器展示的账号名（本平台用户名）
 * @param digits       验证码位数
 * @param period       步长（秒）
 * @param algorithm    摘要算法
 */
public record TwoFactorEnrollResponse(
        String secret,
        String otpauthUri,
        String issuer,
        String accountName,
        int digits,
        int period,
        String algorithm
) {
}