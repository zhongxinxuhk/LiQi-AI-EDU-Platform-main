package cn.sec.hn.lqedu.iam;

public record TodayCampusConfigResponse(
        boolean enabled,
        String appId,
        String appSecret,
        boolean configured,
        String scopes,
        String redirectUri
) {
}
