package cn.sec.hn.lqedu.iam;

public record FeishuAppSyncItem(
        String channelId,
        String organization,
        String appId,
        String appSecret,
        String scopes,
        String redirectUri,
        Boolean enabled
) {
}
