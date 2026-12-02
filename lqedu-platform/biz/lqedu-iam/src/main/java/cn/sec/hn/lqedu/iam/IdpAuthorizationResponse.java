package cn.sec.hn.lqedu.iam;

public record IdpAuthorizationResponse(
        String authorizationUrl,
        String mode
) {
}