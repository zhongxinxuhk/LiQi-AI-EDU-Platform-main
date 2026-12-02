package cn.sec.hn.lqedu.iam;

public record FeishuAppResponse(
        String channelId,
        String organization,
        String appId,
        String appSecret,
        boolean enabled
) {
}
