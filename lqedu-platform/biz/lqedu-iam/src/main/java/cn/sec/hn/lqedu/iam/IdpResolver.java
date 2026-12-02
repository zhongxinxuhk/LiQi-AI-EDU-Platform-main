package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.error.ApiException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 从 IAM 运行期快照解析登录所需的组织/身份源，并解密身份源密钥。
 */
@Component
public class IdpResolver {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final JdbcTemplate jdbc;
    private final IamSecretCodec secrets;

    public IdpResolver(JdbcTemplate jdbc, IamSecretCodec secrets) {
        this.jdbc = jdbc;
        this.secrets = secrets;
    }

    public List<IdpContext> listActive() {
        return jdbc.query("""
                SELECT o.id AS organization_id, o.code AS organization_code,
                       o.name AS organization_name,
                       i.id AS idp_id, i.channel_id, i.name AS idp_name, i.type, i.mode,
                       i.endpoint, i.client_id, i.secret_cipher, i.config_json,
                       i.priority, i.is_default
                  FROM iam_org_idp i
                  JOIN iam_organization o ON o.id = i.organization_id
                 WHERE o.status = 'ACTIVE'
                   AND i.enabled = TRUE
                 ORDER BY o.name, o.code, i.is_default DESC, i.priority, i.id
                """, (rs, rowNum) -> map(
                rs.getObject("organization_id", UUID.class),
                rs.getString("organization_code"),
                rs.getString("organization_name"),
                rs.getObject("idp_id", UUID.class),
                rs.getString("channel_id"),
                rs.getString("idp_name"),
                rs.getString("type"),
                rs.getString("mode"),
                rs.getString("endpoint"),
                rs.getString("client_id"),
                rs.getString("secret_cipher"),
                rs.getString("config_json")
        ));
    }

    public Optional<IdpContext> findActive(String orgCode, String idpId) {
        if (!hasText(orgCode) || !hasText(idpId)) {
            return Optional.empty();
        }
        List<IdpContext> rows = jdbc.query("""
                SELECT o.id AS organization_id, o.code AS organization_code,
                       o.name AS organization_name,
                       i.id AS idp_id, i.channel_id, i.name AS idp_name, i.type, i.mode,
                       i.endpoint, i.client_id, i.secret_cipher, i.config_json,
                       i.priority, i.is_default
                  FROM iam_org_idp i
                  JOIN iam_organization o ON o.id = i.organization_id
                 WHERE o.code = ?
                   AND o.status = 'ACTIVE'
                   AND i.enabled = TRUE
                   AND (CAST(i.id AS VARCHAR) = ? OR i.channel_id = ?)
                 ORDER BY CASE WHEN CAST(i.id AS VARCHAR) = ? THEN 0 ELSE 1 END
                 LIMIT 1
                """, (rs, rowNum) -> map(
                rs.getObject("organization_id", UUID.class),
                rs.getString("organization_code"),
                rs.getString("organization_name"),
                rs.getObject("idp_id", UUID.class),
                rs.getString("channel_id"),
                rs.getString("idp_name"),
                rs.getString("type"),
                rs.getString("mode"),
                rs.getString("endpoint"),
                rs.getString("client_id"),
                rs.getString("secret_cipher"),
                rs.getString("config_json")
        ), orgCode.strip(), idpId.strip(), idpId.strip(), idpId.strip());
        return rows.stream().findFirst();
    }

    public IdpContext requireActive(String orgCode, String idpId) {
        return findActive(orgCode, idpId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "组织或身份源不存在、已停用。"));
    }

    /**
     * 兼容旧飞书入口：按 app_id 映射到已配置的 FEISHU 身份源；未传 app_id 时仅在唯一身份源时兜底。
     */
    public IdpContext requireByAppId(String appId) {
        if (!hasText(appId)) {
            List<IdpContext> idps = listActive().stream()
                    .filter(idp -> "FEISHU".equalsIgnoreCase(idp.type()))
                    .toList();
            if (idps.isEmpty()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "飞书登录尚未配置或未启用。");
            }
            if (idps.size() > 1) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "存在多个飞书组织应用，请先选择所属组织。");
            }
            return idps.get(0);
        }
        List<IdpContext> rows = jdbc.query("""
                SELECT o.id AS organization_id, o.code AS organization_code,
                       o.name AS organization_name,
                       i.id AS idp_id, i.channel_id, i.name AS idp_name, i.type, i.mode,
                       i.endpoint, i.client_id, i.secret_cipher, i.config_json,
                       i.priority, i.is_default
                  FROM iam_org_idp i
                  JOIN iam_organization o ON o.id = i.organization_id
                 WHERE o.status = 'ACTIVE'
                   AND i.enabled = TRUE
                   AND i.type = 'FEISHU'
                   AND i.client_id = ?
                 ORDER BY i.priority, i.id
                 LIMIT 1
                """, (rs, rowNum) -> map(
                rs.getObject("organization_id", UUID.class),
                rs.getString("organization_code"),
                rs.getString("organization_name"),
                rs.getObject("idp_id", UUID.class),
                rs.getString("channel_id"),
                rs.getString("idp_name"),
                rs.getString("type"),
                rs.getString("mode"),
                rs.getString("endpoint"),
                rs.getString("client_id"),
                rs.getString("secret_cipher"),
                rs.getString("config_json")
        ), appId.strip());
        return rows.stream().findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "飞书应用不存在或已停用。"));
    }

    private IdpContext map(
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
            String secretCipher,
            String configJson
    ) {
        return new IdpContext(
                organizationId,
                organizationCode,
                organizationName,
                idpId,
                channelId,
                idpName,
                type == null ? null : type.toUpperCase(),
                mode,
                endpoint,
                clientId,
                secrets.decrypt(secretCipher),
                config(configJson)
        );
    }

    private Map<String, Object> config(String raw) {
        if (raw == null || raw.isBlank()) {
            return Map.of();
        }
        try {
            JsonNode node = JSON.readTree(raw);
            if (node.isTextual()) {
                node = JSON.readTree(node.asText());
            }
            return JSON.convertValue(node, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception exception) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "身份源协议参数损坏。");
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}