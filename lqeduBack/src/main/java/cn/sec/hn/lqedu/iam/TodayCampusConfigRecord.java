package cn.sec.hn.lqedu.iam;

public record TodayCampusConfigRecord(
        boolean enabled,
        String appId,
        String appSecret,
        String scopes,
        String redirectUri
) {
}
