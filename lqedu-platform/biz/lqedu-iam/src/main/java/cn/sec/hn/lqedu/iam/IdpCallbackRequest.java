package cn.sec.hn.lqedu.iam;

public record IdpCallbackRequest(
        String orgCode,
        String idpId,
        String code,
        String state,
        String redirectUri
) {
}