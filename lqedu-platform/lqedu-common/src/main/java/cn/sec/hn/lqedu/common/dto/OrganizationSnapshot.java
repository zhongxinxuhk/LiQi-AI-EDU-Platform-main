package cn.sec.hn.lqedu.common.dto;

import java.util.List;
import java.util.Map;

/**
 * 控制台推送到 IAM 的组织运行期快照 [TD-7.4.2]。
 *
 * <p>控制台是配置主数据源，IAM 保存最后一次成功快照。快照只包含运行期认证所需字段：
 * 组织、域名、身份源及协议参数；密钥仅在传输层出现，落库前由 IAM 重新加密。</p>
 */
public record OrganizationSnapshot(List<Organization> organizations) {

    public record Organization(
            String id,
            String code,
            String name,
            String shortName,
            String unifiedSocialCreditCode,
            String status,
            List<Domain> domains,
            List<IdentityProvider> idps
    ) {
    }

    public record Domain(
            String id,
            String domain,
            boolean primary
    ) {
    }

    public record IdentityProvider(
            String id,
            String name,
            String type,
            String mode,
            String endpoint,
            String clientId,
            String secret,
            Map<String, Object> config,
            int priority,
            boolean isDefault,
            boolean enabled
    ) {
    }
}