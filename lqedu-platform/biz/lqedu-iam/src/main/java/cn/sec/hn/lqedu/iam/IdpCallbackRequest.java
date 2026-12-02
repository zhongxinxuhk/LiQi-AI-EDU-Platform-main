package cn.sec.hn.lqedu.iam;

public record IdpCallbackRequest(
        String orgCode,
        String idpId,
        String code,
        String state,
        String redirectUri,
        String username,
        String password
) {
    /**
     * 兼容只使用 code/state 的 REDIRECT 协议调用方。
     */
    public IdpCallbackRequest(String orgCode, String idpId, String code,
                              String state, String redirectUri) {
        this(orgCode, idpId, code, state, redirectUri, null, null);
    }
}