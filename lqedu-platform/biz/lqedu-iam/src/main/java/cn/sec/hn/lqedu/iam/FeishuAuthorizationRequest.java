package cn.sec.hn.lqedu.iam;

public record FeishuAuthorizationRequest(String redirectUri, String state, String appId) {
}
