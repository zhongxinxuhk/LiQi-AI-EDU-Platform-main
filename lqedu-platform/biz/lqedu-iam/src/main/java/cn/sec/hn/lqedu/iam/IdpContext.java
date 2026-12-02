package cn.sec.hn.lqedu.iam;

import java.util.Map;
import java.util.UUID;

/**
 * 运行期解析后的组织身份源。密钥只在服务端内存中使用，不进入任何响应。
 */
public record IdpContext(
        UUID organizationId,
        String organizationCode,
        String organizationName,
        UUID idpId,
        String channelId,
        String idpName,
        String type,
        String mode,
        String endpoint,
        String clientId,
        String secret,
        Map<String, Object> config
) {
    public String configText(String key) {
        if (config == null) {
            return null;
        }
        Object value = config.get(key);
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }
}