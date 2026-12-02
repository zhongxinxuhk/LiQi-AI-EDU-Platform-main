package cn.sec.hn.lqedu.iam;

/**
 * 按身份源类型路由的登录适配器。新增 CAS/OIDC/SAML/LDAP 时实现本接口，不改登录编排。
 */
public interface IdpAuthenticator {

    String type();

    String authorizationUrl(IdpContext idp, String redirectUri, String state);

    AuthenticatedIdentity authenticate(IdpContext idp, String code, String redirectUri);
}