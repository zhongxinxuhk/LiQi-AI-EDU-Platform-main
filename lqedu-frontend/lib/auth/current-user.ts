import "server-only";

import { redirect } from "next/navigation";
import { BackendResponseError, backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { expectAuthenticatedIdentity, type AuthenticatedIdentity, type AuthRole } from "@/lib/auth/identity";
import { isRoleDenied } from "@/lib/auth/role-guard";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.auth");

export class UserNotFoundError extends Error {
  constructor(public userId: string) {
    super(t("userNotFound"));
    this.name = "UserNotFoundError";
  }
}

/**
 * 取当前会话对应的用户身份。
 *
 * <p>返回值中的 `null` **不等于「未登录」**：本函数的全部调用点都落在 `proxy.ts` 的
 * 保护前缀（`/student`、`/teacher`、`/admin`）之内，没有合法且角色匹配的会话的请求
 * 在 proxy 层就被 302 走了，根本到不了这里。所以 `null` 只代表
 * **「会话有效，但身份取不到」**（后端不可达 / 5xx / 响应体不符合契约）。
 * 因此展示层不能把 `null` 渲染成「未登录用户」之类的登录态结论，
 * 详见 `lib/auth/user-display.ts` 里的 `IDENTITY_UNAVAILABLE` 常量说明。
 *
 * @throws {UserNotFoundError} 后端明确回了 404 —— 会话里的用户在后端已不存在
 *   （被删除 / 停用）。此时调用方应清掉本地会话并跳登录页，而不是继续渲染半个页面。
 */
export async function getCurrentIdentity(): Promise<AuthenticatedIdentity | null> {
  const session = await getSession();
  if (!session) {
    return null;
  }
  try {
    // 上游 2xx 形状不符 → BackendShapeError → 下方 catch 归为「身份取不到」（null），
    // 与函数契约一致；不校验的话坏身份会穿透到布局层 `identity.roles.includes(...)` 炸成 500。
    return expectAuthenticatedIdentity(
      await backendAdminJson<unknown>(`/api/admin/iam/users/${session.userId}`),
      "/api/admin/iam/users/{userId}",
    );
  } catch (error) {
    // 按「错误类型 + 原始状态码」判定，不按错误文案嗅探。
    //
    // 这里曾经写的是 `error instanceof Error && error.message === "用户不存在"`，
    // 而它**永远不可能匹配**：后端 ApiExceptionHandler 把 exception.getMessage() 原样
    // 透传进 ApiErrorResponse，IamService 抛的是
    // `new ApiException(HttpStatus.NOT_FOUND, "用户不存在。")` —— 句末带一个全角句号。
    // 后果：deleteSession() + redirect("/login") 这条「失效会话清理」路径从未执行过，
    // 一个指向已删除用户的会话会一直留在浏览器里，页面则退化成一个似是而非的「未登录用户」。
    // 传输层早已把后端原始状态码挂在 BackendResponseError.status 上，直接用它即可。
    if (error instanceof BackendResponseError && error.status === 404) {
      throw new UserNotFoundError(session.userId);
    }
    console.warn("Current identity fetch failed", error);
    return null;
  }
}

/**
 * 会话里的用户在后端已不存在时的统一出口：清掉本地会话并跳登录页。
 *
 * <p><b>⚠️ 绝不要在这里直接 `deleteSession()`。</b>
 * 本函数运行在页面 / 布局的 <b>RSC 渲染期</b>，而 Next 只允许在 Server Action 或
 * Route Handler 里写 cookie，直接调用会抛
 * <pre>Error: Cookies can only be modified in a Server Action or Route Handler.</pre>
 * → 整页 500（2026-10-05 实测复现，服务端 digest 970001185）。
 *
 * <p>所以「清会话」这一步交给 `/api/auth/session-expired` —— 那是一个路由处理器，
 * 也就是合法的 cookie 写入点 —— 本函数只负责跳过去。
 *
 * <p>六个调用点（三端的 layout / settings，学生资料页）共用这一处。别再把
 * `await deleteSession(); redirect("/login");` 抄回各处：它看起来对，跑起来是 500。
 */
export function redirectToLoginAfterUserRemoved(): never {
  redirect("/api/auth/session-expired");
}

/**
 * 布局级角色网关（P1-13）：身份取到且角色不符 → 跳 `/forbidden`；
 * 身份取不到（null）不拦截 —— 错误态不伪装成权限结论，交给展示层降级。
 * 判定见 `lib/auth/role-guard.ts`（纯函数，带单测）。
 */
export function requireIdentityRole(identity: AuthenticatedIdentity | null, role: AuthRole): void {
  if (isRoleDenied(identity, role)) {
    redirect("/forbidden");
  }
}
