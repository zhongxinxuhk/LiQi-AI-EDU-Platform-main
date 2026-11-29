package cn.sec.hn.lqedu.iam;

public record TodayCampusConfigRequest(
        Boolean enabled,
        String appId,
        String appSecret,
        String scopes,
        String redirectUri
) {
}
