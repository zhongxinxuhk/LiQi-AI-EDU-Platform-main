import "server-only";
import { requireRole } from "@/lib/bff";

/**
 * 管理端会话守卫。
 *
 * <p>实现已收敛到 {@link requireRole}（见 {@code lib/bff.ts}）：满足则返回会话，
 * 否则抛携带 403 的 `BffError`，由 `withBff` 统一映射为响应。
 * 过去这里抛的是普通 `Error("需要管理员权限。")`，逼得 47 处 BFF 用
 * `message.includes("管理员")` 去反推 403 —— 那个脆弱契约已随本次改造废除。
 */
export async function requireAdminSession() {
  return requireRole("admin");
}

export function adminActorHeaders(userId: string) {
  return {
    "X-LQEDU-Actor-User-Id": userId,
  };
}
