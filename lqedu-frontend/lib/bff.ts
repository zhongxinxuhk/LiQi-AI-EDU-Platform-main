import "server-only";
import { NextResponse } from "next/server";
import {
  BackendResponseError,
  BackendSessionExpiredError,
  BackendShapeError,
  BackendUnavailableError,
} from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { getTranslations } from "@/lib/static-translations";
import type { SessionPayload, UserRole } from "@/shared/types/auth";

const t = getTranslations("Api.common");

/**
 * BFF 统一错误与处理器封装。
 *
 * <p><b>为什么需要这个模块</b>：此前各条 BFF 路由都在 catch 里用
 * `message.includes("管理员")` 这类<b>错误文案嗅探</b>反推 HTTP 状态码，并把
 * `error.message` 原样转发给浏览器。由此带来三类问题：
 * <ol>
 *   <li>状态码由<b>文案</b>决定 —— 改一句提示语就可能把 403 变成 400；</li>
 *   <li>「后端不可达」与「后端返回了业务错误」被混为一谈（都是 400）；</li>
 *   <li>后端 5xx 的内部细节有机会透给前端。</li>
 * </ol>
 *
 * <p>本模块用<b>显式错误类型</b>取代字符串嗅探：{@link BffError} 自带可信的
 * {@link BffError.status}，各路由只负责「抛什么」，不再负责「映射成几」。
 * 状态码判据只存在于 {@link normalizeError} 一处。
 */

export type BffErrorCode =
  | "UNAUTHORIZED"
  | "FORBIDDEN"
  | "BAD_REQUEST"
  | "NOT_FOUND"
  | "CONFLICT"
  | "UPSTREAM"
  | "UNAVAILABLE"
  | "INTERNAL";

/** 携带可信 HTTP 状态码的错误。客户端可见文案与内部诊断信息严格分离。 */
export class BffError extends Error {
  /** 返回给客户端的 HTTP 状态码。 */
  readonly status: number;
  readonly code: BffErrorCode;
  /** 仅进服务端日志，绝不返回给客户端。 */
  readonly detail?: string;

  constructor(status: number, code: BffErrorCode, message: string, detail?: string) {
    super(message);
    this.name = "BffError";
    this.status = status;
    this.code = code;
    this.detail = detail;
  }

  static unauthorized(message = t("unauthorized")) {
    return new BffError(401, "UNAUTHORIZED", message);
  }

  static forbidden(message = t("forbidden")) {
    return new BffError(403, "FORBIDDEN", message);
  }

  static badRequest(message: string) {
    return new BffError(400, "BAD_REQUEST", message);
  }

  static notFound(message = t("notFound")) {
    return new BffError(404, "NOT_FOUND", message);
  }

  static conflict(message: string) {
    return new BffError(409, "CONFLICT", message);
  }

  /** 后端返回了 4xx：其文案本就是给使用者看的，原样透传；其余归 502。 */
  static upstream(status: number, message: string) {
    return new BffError(status >= 400 && status < 500 ? status : 502, "UPSTREAM", message);
  }

  static unavailable(message = t("backendUnavailable")) {
    return new BffError(503, "UNAVAILABLE", message);
  }

  static internal(message = t("internal")) {
    return new BffError(500, "INTERNAL", message);
  }
}

/**
 * 把任意异常归一到 {@link BffError} —— 这里是全站**唯一**的状态码判据。
 *
 * <p>判定顺序即优先级：业务显式声明的错误 > 后端响应错误 > 传输层不可达 >
 * 输入格式问题 > 兜底内部错误。
 */
function normalizeError(error: unknown, fallback: string): BffError {
  if (error instanceof BffError) {
    return error;
  }
  // 令牌续期被后端明确拒绝（P0-2 子束 1）：会话凭据已不可用，传输层已清会话（fail-closed）。
  // 回 401 引导重新登录；不得归 5xx —— 那会被客户端当成「稍后重试」而卡在坏会话上。
  if (error instanceof BackendSessionExpiredError) {
    return BffError.unauthorized(error.message);
  }
  // 后端返回了非 2xx：状态码透传（4xx）/ 归 502（5xx）。
  if (error instanceof BackendResponseError) {
    return BffError.upstream(error.status, error.message);
  }
  // 请求根本没送达后端（连接被拒 / DNS 失败 / 超时）。
  if (error instanceof BackendUnavailableError) {
    return BffError.unavailable();
  }
  // 上游 2xx 但应答形状不符契约：属上游故障，归一为 502 —— 契约漂移不得在下游
  // 解引用处炸成 500（那会把上游问题误报成 BFF 自身缺陷，误导告警与排障）。
  if (error instanceof BackendShapeError) {
    console.error("Backend payload shape violation", { detail: error.detail });
    return new BffError(502, "UPSTREAM", t("backendRequestFailed"));
  }
  // JSON 解析失败等，属调用方输入问题。
  if (error instanceof SyntaxError) {
    return BffError.badRequest(t("badRequest"));
  }
  return BffError.internal(fallback);
}

/** 错误本身是否已携带可信状态码（携带时不允许被 override 覆盖）。 */
function hasExplicitStatus(error: unknown): boolean {
  return error instanceof BffError
    || error instanceof BackendResponseError
    || error instanceof BackendSessionExpiredError;
}

/**
 * 统一错误响应 —— 取代各路由 catch 里的 `error.message` 直传 + `includes(...)` 嗅探。
 *
 * <p>4xx 使用业务文案；5xx 只回通用提示，内部细节只写服务端日志。
 *
 * @param statusOverride 仅供「错误自身不带状态码」的场合（如代理网关固定回 502）；
 *                       显式抛出的 {@link BffError} 与后端返回的状态码不会被它覆盖。
 */
export function bffError(error: unknown, fallback: string, statusOverride?: number): NextResponse {
  const normalized = normalizeError(error, fallback);
  const status = statusOverride !== undefined && !hasExplicitStatus(error)
    ? statusOverride
    : normalized.status;

  if (normalized.code === "INTERNAL") {
    // 只对「意料之外」的异常在此记录。传输层失败与后端非 2xx 已分别在
    // fetchBackend / readBackendJson 内记录，避免重复刷日志。
    console.error("BFF handler failed unexpectedly", {
      fallback,
      detail: error instanceof Error ? `${error.name}: ${error.message}` : String(error),
    });
  }

  return NextResponse.json(
    { message: normalized.message },
    { status, headers: { "Cache-Control": "no-store" } },
  );
}

/**
 * 只取「分类后的客户端文案」，不构造响应。
 *
 * <p>供重定向式路由（OAuth 回调 / 授权发起）复用同一套判据 —— 它们必须以 302
 * 回登录页而不是 JSON，但同样不该把 Node 的原始错误文本塞进 URL。
 */
export function bffMessage(error: unknown, fallback: string): string {
  return normalizeError(error, fallback).message;
}

/** 保证响应不被浏览器 / CDN 缓存；已显式声明过的不覆盖。 */
function ensureNoStore(response: Response): Response {
  if (response.headers.has("cache-control")) {
    return response;
  }
  try {
    response.headers.set("Cache-Control", "no-store");
    return response;
  } catch {
    // 少数 Response（如 fetch 直接返回的）headers 只读，退化为重建。
    const headers = new Headers(response.headers);
    headers.set("Cache-Control", "no-store");
    return new Response(response.body, {
      status: response.status,
      statusText: response.statusText,
      headers,
    });
  }
}

/**
 * 统一处理器包装：错误→HTTP 映射 + 禁止缓存。
 *
 * <p>用法：
 * ```ts
 * export const GET = withBff(async (request: Request, { params }: Ctx) => {
 *   const session = await requireRole("teacher");
 *   return NextResponse.json(await backendAdminJson(`/api/admin/teachers/${session.userId}/dashboard`));
 * }, "获取教学工作台数据失败。");
 * ```
 *
 * <p>⚠️ 该包装**不重写 handler 的入参**：`request` / `params` 原样透传，
 * 故迁移前后用法完全一致，也不会凭空造出「未使用的参数」。
 */
export function withBff<TArgs extends unknown[]>(
  handler: (request: Request, ...args: TArgs) => Promise<Response> | Response,
  fallback = t("internal"),
): (request: Request, ...args: TArgs) => Promise<Response> {
  return async (request: Request, ...args: TArgs) => {
    try {
      return ensureNoStore(await handler(request, ...args));
    } catch (error) {
      return bffError(error, fallback);
    }
  };
}

/**
 * 声明式角色守卫：满足则返回会话，否则抛 {@link BffError}（由 withBff 统一映射）。
 *
 * <p>取代散落各处的
 * `if (!session || session.role !== "x") return NextResponse.json({...}, { status: 403 })`：
 * 后者让「权限不足」绕过统一错误出口，也就无法被统一观测与脱敏。
 */
export async function requireRole(role: UserRole): Promise<SessionPayload> {
  const session = await getSession();
  if (!session) {
    throw BffError.unauthorized();
  }
  if (session.role !== role || !session.roles.includes(role)) {
    throw BffError.forbidden(
      role === "admin"
        ? t("needAdmin")
        : role === "teacher"
          ? t("needTeacher")
          : t("needStudent"),
    );
  }
  return session;
}
