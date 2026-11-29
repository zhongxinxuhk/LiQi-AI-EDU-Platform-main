package cn.sec.hn.lqedu.iam;

public record FeishuConfigResponse(
        boolean enabled,
        String appId,
        String appSecret,
        boolean configured,
        String scopes,
        String redirectUri
) {
}
