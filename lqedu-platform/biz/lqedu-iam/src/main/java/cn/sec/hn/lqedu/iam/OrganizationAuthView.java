package cn.sec.hn.lqedu.iam;

import java.util.List;
import java.util.UUID;

/**
 * 登录页可见的组织与启用身份源，不包含任何密钥。
 */
public record OrganizationAuthView(
        UUID id,
        String code,
        String name,
        String shortName,
        List<IdpOption> idps
) {
    public record IdpOption(
            UUID id,
            String channelId,
            String name,
            String type,
            String mode,
            int priority,
            boolean isDefault
    ) {
    }
}