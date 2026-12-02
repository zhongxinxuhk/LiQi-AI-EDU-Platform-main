package cn.sec.hn.lqedu.iam;

public record FeishuCallbackRequest(String code, String redirectUri, String appId) {
}
