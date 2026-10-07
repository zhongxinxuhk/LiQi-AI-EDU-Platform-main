package cn.sec.hn.lqedu.iam;

import java.time.OffsetDateTime;

/**
 * 两步验证状态响应。
 *
 * @param enabled               是否已启用（登录时强制校验）
 * @param pending               是否存在尚未确认的登记（用户在录入认证器途中）
 * @param enabledAt             启用时间；未启用时为 null
 * @param backupCodesRemaining  未消费备用码数量；未启用时为 0
 */
public record TwoFactorStatusResponse(
        boolean enabled,
        boolean pending,
        OffsetDateTime enabledAt,
        int backupCodesRemaining
) {
}