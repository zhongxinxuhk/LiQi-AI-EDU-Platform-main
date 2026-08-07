package cn.sec.hn.lqedu.iam;

public record FeishuConfigRequest(
        Boolean enabled,
        String appId,
        String appSecret,
        String scopes,
        String redirectUri
) {
}
