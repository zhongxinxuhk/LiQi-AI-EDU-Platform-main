package cn.sec.hn.lqedu.iam;

public record FeishuConfigRecord(
        boolean enabled,
        String appId,
        String appSecret,
        String scopes,
        String redirectUri
) {
}
