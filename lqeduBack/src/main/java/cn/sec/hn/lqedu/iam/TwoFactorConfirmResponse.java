package cn.sec.hn.lqedu.iam;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 两步验证启用确认响应。
 *
 * @param backupCodes 一次性备用码明文（仅此一次返回，服务端只留哈希）
 * @param enabledAt   启用时间
 */
public record TwoFactorConfirmResponse(List<String> backupCodes, OffsetDateTime enabledAt) {
}