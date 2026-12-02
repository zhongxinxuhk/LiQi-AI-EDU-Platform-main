package cn.sec.hn.lqedu.iam;

/**
 * 登录页可选择的飞书组织应用，不包含任何密钥。
 */
public record FeishuAppOption(String appId, String organization) {
}
