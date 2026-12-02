package cn.sec.hn.lqedu.iam;

/**
 * 新登录入口只接受组织 code 与身份源 id，不再接受 appId。
 */
public record IdpAuthorizeRequest(
        String orgCode,
        String idpId,
        String redirectUri,
        String state
) {
}