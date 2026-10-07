import type { AuthRole, AuthenticatedIdentity } from "@/lib/auth/identity";

/**
 * 布局级「权威角色复核」的纯判定（无 server-only 依赖，可单测）。
 *
 * <p>`proxy.ts` 已在边缘按会话令牌里的 `role`/`roles` 做网关；这里是第二道，
 * 以**后端用户记录**（`getCurrentIdentity`）为准复核角色，兜住
 * 「令牌签发后角色被后台调整」的窗口（令牌有效期 7 天）。
 *
 * <p>`identity === null` 表示「会话有效但身份取不到」（后端不可达 / 响应不符契约），
 * **不是权限结论** —— 返回 false（不拒绝），由展示层按既有口径降级为「身份信息不可用」，
 * 避免把故障伪装成「无权限」。
 */
export function isRoleDenied(identity: AuthenticatedIdentity | null, role: AuthRole): boolean {
  return identity !== null && !identity.roles.includes(role);
}