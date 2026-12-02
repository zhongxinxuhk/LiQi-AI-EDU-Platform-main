package cn.sec.hn.lqedu.iam;

public record FeishuAppRecord(
        String channelId,
        String organization,
        String appId,
        String appSecret,
        String scopes,
        String redirectUri,
        boolean enabled
) {
}
