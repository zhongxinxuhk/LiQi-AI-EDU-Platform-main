package cn.sec.hn.lqedu.iam;

/**
 * 密码登录请求。
 *
 * @param username 账号
 * @param password 密码
 * @param totpCode 两步验证码（已开启两步验证的账号必填，可含备用码）
 * @param purpose  校验用途：{@code login}（默认，缺省即登录）或
 *                 {@code verify-password}（会话内的当前密码步进校验，不做两步验证拦截）。
 *                 会话签发只发生在 BFF 的登录路由，本字段不影响任何会话的签发。
 */
public record PasswordLoginRequest(String username, String password, String totpCode, String purpose) {
}
