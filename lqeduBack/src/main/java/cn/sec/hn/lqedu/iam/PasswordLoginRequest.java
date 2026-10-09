package cn.sec.hn.lqedu.iam;

/**
 * 密码登录请求。
 *
 * @param username 账号
 * @param password 密码
 * @param totpCode 两步验证码（已开启两步验证的账号必填，可含备用码）
 * @param purpose  校验用途：{@code login}（默认，缺省即登录）或
 *                 {@code verify-password}（只验证密码、不做两步验证拦截：改密步进校验用；
 *                 登录路由在「替换会话」重试时也会用它 —— 前提是 BFF 已验签「两步验证
 *                 刚通过」的短时票据，见 lib/auth/two-factor-ticket.ts）。
 *                 会话签发只发生在 BFF 的登录路由，本字段不影响任何会话的签发。
 * @param deviceId 登录设备标识（P0-2 子束 1）：dual / bearer 模式下写入签发的令牌，
 *                 续期时校验一致；旧 BFF 不上送时为 {@code null}（令牌按未绑定设备处理）。
 */
public record PasswordLoginRequest(String username, String password, String totpCode, String purpose, String deviceId) {
}
