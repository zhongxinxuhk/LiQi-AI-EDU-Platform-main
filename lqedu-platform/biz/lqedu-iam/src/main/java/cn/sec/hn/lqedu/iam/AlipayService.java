package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.error.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * 支付宝开放平台网页授权登录。
 *
 * <p>支付宝的 token 与用户信息接口都走 gateway.do，参数必须使用应用私钥做 RSA2 签名。
 * 组织在 IAM 中填写的密钥可以是 PKCS#8 私钥（PEM 或纯 Base64）。</p>
 */
@Service
public class AlipayService extends AbstractOAuth2IdpService {

    private static final OAuth2Provider PROVIDER = new OAuth2Provider(
            "ALIPAY",
            "alipay",
            "支付宝",
            "https://openauth.alipay.com/oauth2/publicAppAuthorize.htm",
            "https://openapi.alipay.com/gateway.do",
            "https://openapi.alipay.com/gateway.do",
            "auth_user",
            "app_id",
            false
    );
    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public AlipayService(RestClient.Builder restClientBuilder, ObjectMapper objectMapper) {
        super(restClientBuilder, objectMapper);
    }

    @Override
    protected OAuth2Provider provider() {
        return PROVIDER;
    }

    @Override
    protected Token exchangeToken(IdpContext idp, String code, String redirectUri) {
        Map<String, String> params = signedParams(
                idp, "alipay.system.oauth.token",
                Map.of("grant_type", "authorization_code", "code", code));
        JsonNode response = postForm(
                tokenUrl(idp), form(params), null, "支付宝 token 换取失败");
        JsonNode payload = response.path("alipay_system_oauth_token_response");
        if (!payload.isObject()) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "支付宝 token 换取失败：" + alipayError(response));
        }
        String accessToken = text(payload, "access_token");
        if (accessToken == null) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "支付宝 token 换取失败：" + firstText(text(payload, "sub_msg"), text(payload, "msg"), "未返回 access_token"));
        }
        return new Token(accessToken, null, payload);
    }

    @Override
    protected OAuth2User fetchUser(IdpContext idp, Token token) {
        Map<String, String> params = signedParams(
                idp, "alipay.user.info.share",
                Map.of("auth_token", token.accessToken()));
        JsonNode response = postForm(
                userinfoUrl(idp), form(params), null, "支付宝用户信息获取失败");
        JsonNode payload = response.path("alipay_user_info_share_response");
        if (!payload.isObject()) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "支付宝用户信息获取失败：" + alipayError(response));
        }
        String code = text(payload, "code");
        String userId = text(payload, "user_id");
        if (code != null && !"10000".equals(code)) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "支付宝用户信息获取失败：" + firstText(text(payload, "sub_msg"), text(payload, "msg"), code));
        }
        if (userId == null) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "支付宝未返回 user_id。");
        }
        String nickname = text(payload, "nick_name", "nickname");
        return new OAuth2User(
                userId,
                userId,
                null,
                null,
                userId,
                firstText(nickname, userId),
                text(payload, "avatar"),
                text(payload, "email"),
                text(payload, "mobile"),
                joinNonBlank(" / ", text(payload, "province"), text(payload, "city")),
                raw(payload)
        );
    }

    private Map<String, String> signedParams(
            IdpContext idp,
            String method,
            Map<String, String> businessParams
    ) {
        String appId = requireText(idp.clientId(), "支付宝身份源未配置 App ID。");
        String privateKey = firstText(
                idp.configText("privateKey"),
                idp.configText("appPrivateKey"),
                idp.secret());
        if (privateKey == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "支付宝身份源未配置应用私钥。");
        }

        Map<String, String> params = new LinkedHashMap<>();
        params.put("app_id", appId);
        params.put("method", method);
        params.put("format", "JSON");
        params.put("charset", "utf-8");
        params.put("sign_type", "RSA2");
        params.put("timestamp", LocalDateTime.now(ZoneId.of("Asia/Shanghai")).format(TIMESTAMP));
        params.put("version", "1.0");
        params.putAll(businessParams);
        params.put("sign", sign(params, privateKey));
        return params;
    }

    private MultiValueMap<String, String> form(Map<String, String> params) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        params.forEach(form::add);
        return form;
    }

    private String sign(Map<String, String> params, String privateKey) {
        String content = new TreeMap<>(params).entrySet().stream()
                .filter(entry -> entry.getValue() != null && !entry.getValue().isBlank())
                .filter(entry -> !"sign".equals(entry.getKey()))
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .collect(Collectors.joining("&"));
        try {
            PrivateKey key = KeyFactory.getInstance("RSA").generatePrivate(
                    new PKCS8EncodedKeySpec(Base64.getDecoder().decode(normalizeKey(privateKey))));
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(key);
            signature.update(content.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(signature.sign());
        } catch (Exception exception) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "支付宝应用私钥无效，请使用 PKCS#8 RSA 私钥。");
        }
    }

    private String normalizeKey(String privateKey) {
        return privateKey
                .replaceAll("-----BEGIN [^-]+-----", "")
                .replaceAll("-----END [^-]+-----", "")
                .replaceAll("\\s", "");
    }

    private String alipayError(JsonNode response) {
        JsonNode error = response.path("error_response");
        if (error.isObject()) {
            return firstText(
                    text(error, "sub_msg"),
                    text(error, "msg"),
                    text(error, "sub_code"),
                    text(error, "code"),
                    "未知错误");
        }
        return firstText(text(response, "sub_msg"), text(response, "msg"), "响应格式异常");
    }
}
