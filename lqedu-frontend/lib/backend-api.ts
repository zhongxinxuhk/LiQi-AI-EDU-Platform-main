import "server-only";
import { backendAuthMode } from "@/lib/backend-auth-mode";
import { deleteSession, getSession, persistSessionAuthTokens } from "@/lib/session";
import { getTranslations } from "@/lib/static-translations";
import type { AuthTokens } from "@/shared/types/auth";

const t = getTranslations("Api.common");

const BACKEND_API_URL = process.env.BACKEND_API_URL;
const BACKEND_API_INTERNAL_URL = process.env.BACKEND_API_INTERNAL_URL;
const BACKEND_API_PUBLIC_URL = process.env.BACKEND_API_PUBLIC_URL;
const BACKEND_ADMIN_USERNAME = process.env.BACKEND_ADMIN_USERNAME;
const BACKEND_ADMIN_PASSWORD = process.env.BACKEND_ADMIN_PASSWORD;

/**
 * 后端传输层失败：连接被拒、DNS 解析失败、超时。
 *
 * <p>与「后端返回了错误响应」严格区分——它意味着请求<b>根本没送达</b>。
 * 单独建模的理由：Node 的 `fetch` 在这种情况下抛的是 `TypeError: fetch failed`
 * （超时则是 `TimeoutError`），一旦被各 BFF 的 `error.message` 直接转发，
 * 浏览器就会收到一句英文技术黑话——而这条路径恰恰是线上最常见的故障态。
 */
export class BackendUnavailableError extends Error {
  /** 原始错误的可读描述，仅用于服务端日志，不对外暴露。 */
  readonly detail: string;

  constructor(detail: string) {
    super(t("backendUnavailable"));
    this.name = "BackendUnavailableError";
    this.detail = detail;
  }
}

/**
 * 后端返回了非 2xx。
 *
 * <p>与 {@link BackendUnavailableError} 严格区分：它意味着请求<b>送达了</b>，
 * 后端明确回了错误。携带后端原始状态码，供 {@code lib/bff.ts} 映射为对客户端的
 * 状态码 —— 这样上层就不必再靠「错误文案里有没有某个词」来猜。
 */
export class BackendResponseError extends Error {
  /** 后端返回的原始 HTTP 状态码。 */
  readonly status: number;
  /**
   * 后端错误响应体里的机器可读错误码（可空）。
   *
   * <p>有它才能对特定错误做分支 —— 例如两步验证「缺验证码」不是登录失败，
   * 而要把登录推进到第二步；判据必须是机器码，不能嗅探提示文案（文案一改，
   * 分支就静默失效，且失效方向往往是「错报成登录失败」）。
   */
  readonly code?: string;

  constructor(status: number, message: string, code?: string) {
    super(message);
    this.name = "BackendResponseError";
    this.status = status;
    this.code = code;
  }
}

/**
 * 上游应答违反契约：请求成功（2xx），但响应体形状不符合预期。
 *
 * <p>必须与「BFF 自身缺陷」区分开：不建模的话，形状不符只会在下游的
 * `.filter` / `.map` / `identity.roles.includes(...)` 处炸成 TypeError，
 * 最终以 500「内部错误」示人 —— 把<b>上游契约漂移</b>误报成<b>BFF 缺陷</b>，
 * 误导告警归因与排障方向。由 {@code lib/bff.ts} 归一到 502（上游故障）。
 *
 * <p>{@link detail} 仅进服务端日志，绝不返回给客户端（可能含上游数据片段）。
 */
export class BackendShapeError extends Error {
  readonly detail: string;

  constructor(detail: string) {
    super("Backend payload shape violation");
    this.name = "BackendShapeError";
    this.detail = detail;
  }
}

/**
 * 透明续期被后端明确拒绝（P0-2 子束 1）：会话的令牌对已不可用。
 *
 * <p>与 {@link BackendResponseError} 区分开：那是「后端对某个业务请求回了错」，
 * 由各 BFF 路由按 4xx/5xx 语义转发；本错误表示<b>会话本身的凭据已被后端拒绝</b>
 * （refresh 过期 / 设备不匹配 / 令牌无效），BFF 已清会话，正确动作是回登录页
 * （由 `lib/bff.ts` 归一为 401）。fail-closed：绝不回退到 Basic 旧路径继续试。
 */
export class BackendSessionExpiredError extends Error {
  constructor(message: string) {
    super(message);
    this.name = "BackendSessionExpiredError";
  }
}

/**
 * 断言上游返回的是数组（形状不符 → {@link BackendShapeError}）。
 *
 * <p>供「后端 200 但 body 形状不合契约」的读端点使用：契约漂移归 502，
 * 而不是静默返回空数组（那会造假数据）或在下游解引用处炸成 500。
 */
export function expectBackendArray<T>(value: unknown, endpoint: string): T[] {
  if (!Array.isArray(value)) {
    const observed = value === null ? "null" : typeof value;
    throw new BackendShapeError(`${endpoint} expected JSON array, got ${observed}`);
  }
  return value as T[];
}

/** 后端请求超时上限（毫秒）。与方案 §六.5 约定的 8~10s 对齐。 */
const BACKEND_TIMEOUT_MS = 10_000;

/**
 * 唯一出口：所有发往后端的请求都经此包装。
 *
 * <p>集中在这里做两件事——任何一处漏掉，100+ 个 BFF 就会各自重新踩一遍：
 * ① <b>兜底超时</b>：没有它，后端僵死会把 BFF 一起拖住；
 * ② <b>传输层错误归一化</b>：绝不把 Node 的原始错误文本转发给浏览器。
 */
async function fetchBackend(url: string, init: RequestInit): Promise<Response> {
  try {
    return await fetch(url, {
      ...init,
      // 调用方若自带取消信号则尊重之，否则施加兜底超时。
      signal: init.signal ?? AbortSignal.timeout(BACKEND_TIMEOUT_MS),
    });
  } catch (error) {
    const detail = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
    console.error("Backend transport failure", { url, detail });
    throw new BackendUnavailableError(detail);
  }
}

/** 管理端 Basic 凭据：缺失即失败，且不把变量名回给浏览器。 */
function requireAdminCredential(value: string | undefined, name: string): string {
  const resolved = value?.trim();
  if (!resolved) {
    console.error("Missing required frontend server environment variable", { missing: name });
    // 措辞说明：这条文案会被 lib/bff.ts 原样透传给浏览器（它是 4xx 业务文案）。
    // 全站的错误→状态码映射已改为按错误类型判定，不再依赖文案里有没有某个词，
    // 因此这里措辞自由；但仍刻意不写「权限」二字，避免运维误读成权限问题。
    throw new Error(t("backendCredentialsMissing"));
  }
  return resolved;
}

/** 后端基址必须由环境变量提供，不得内置开发 / 生产默认地址。 */
function backendBaseUrl() {
  const candidates = process.env.NODE_ENV === "production"
    ? [BACKEND_API_PUBLIC_URL, BACKEND_API_URL, BACKEND_API_INTERNAL_URL]
    : [BACKEND_API_URL, BACKEND_API_INTERNAL_URL, BACKEND_API_PUBLIC_URL];

  const configured = candidates.find((value) => value && value.trim());
  if (!configured) {
    // 具体缺哪个变量只进服务端日志，对外给通用中文提示，不泄漏部署细节。
    console.error("Missing required frontend server environment variable", {
      expected: ["BACKEND_API_URL", "BACKEND_API_INTERNAL_URL", "BACKEND_API_PUBLIC_URL"],
      nodeEnv: process.env.NODE_ENV,
    });
    throw new Error(t("backendBaseUrlMissing"));
  }
  return configured;
}

export function backendUrl(path: string) {
  const base = backendBaseUrl();
  return new URL(path, base).toString();
}

async function readBackendJson<T>(response: Response): Promise<T> {
  const contentType = response.headers.get("content-type") ?? "";
  const isJson = contentType.includes("application/json");
  const body = isJson ? await response.json().catch(() => ({})) : {};

  if (!response.ok) {
    console.error("Backend API request failed", {
      url: response.url,
      status: response.status,
      statusText: response.statusText,
      contentType,
    });

    // 5xx 一律脱敏：后端内部错误细节（类名、堆栈、SQL 片段）不得透给浏览器。
    // 完整信息只留在服务端日志里（上面已 console.error）。4xx 属调用方可修正的
    // 业务错误，透传后端的中文提示。
    const message = response.status >= 500
      ? t("backendRequestFailed")
      : typeof body.message === "string"
        ? body.message
        : t("backendHttpFailed", { status: response.status });
    const code = typeof body.code === "string" ? body.code : undefined;
    throw new BackendResponseError(response.status, message, code);
  }

  return body as T;
}

export async function backendJson<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetchBackend(backendUrl(path), {
    ...init,
    headers: {
      "Content-Type": "application/json",
      ...init?.headers,
    },
    cache: "no-store",
  });

  return readBackendJson<T>(response);
}

export function auditForwardHeaders(request: Request) {
  const headers: Record<string, string> = {};
  const forwardedFor = request.headers.get("x-forwarded-for");
  const realIp = request.headers.get("x-real-ip");
  const userAgent = request.headers.get("user-agent");
  if (forwardedFor) headers["X-Forwarded-For"] = forwardedFor;
  if (!forwardedFor && realIp) headers["X-Real-IP"] = realIp;
  if (userAgent) headers["User-Agent"] = userAgent;
  return headers;
}

export async function backendAdminJson<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await backendAdminFetch(path, init);

  return readBackendJson<T>(response);
}

/**
 * 身份/凭据头名（小写；`Headers` 大小写不敏感，按名字删除即可覆盖任意大小写变体）。
 */
const IDENTITY_HEADER_NAMES = ["x-lqedu-actor-user-id", "x-lqedu-actor-role"] as const;

/**
 * 管理端请求头装配 —— 全站**唯一**允许写入身份/凭据头的位置（P1-8 收口）。
 *
 * <p>后端在 P0-2 立项前只能信任 `X-LQEDU-Actor-*`（尚无真实会话），因此这些头
 * 必须只从**服务端会话**派生、且任何 BFF handler 都无法覆盖：调用方传入的同名头
 * （任意大小写）与 `Authorization` 一律先剥离、再用派生值写成。否则一个「把客户端头
 * 透传进 init.headers」的普通拼写错误就会静默伪造身份与审计 actor。
 *
 * <p>Content-Type 缺省 application/json；`FormData` 请求体除外 —— multipart 的
 * Content-Type 必须由 fetch 生成（含 boundary），预置 JSON 会让后端收到错误的类型。
 * 其余自定义头（Accept 等）原样保留。
 */
function buildBackendAdminHeaders(
  initHeaders: HeadersInit | undefined,
  credentials: { basic: string; bearer?: string },
  actorHeaders: Record<string, string>,
  body?: BodyInit | null,
): Headers {
  const headers = new Headers(initHeaders);
  for (const name of IDENTITY_HEADER_NAMES) {
    headers.delete(name);
  }
  headers.delete("authorization");
  if (!headers.has("content-type") && !(body instanceof FormData)) {
    headers.set("Content-Type", "application/json");
  }
  // 二选一，绝不并存：dual / bearer 且会话带令牌时发 Bearer（P0-2 子束 1），否则沿用
  // 服务端 Basic。身份头在 Bearer 路径下仍原样保留 —— 退场是子束 2 的事，且后端
  // dual / bearer 下只认令牌、过滤器直接无视这两个头。
  headers.set(
    "Authorization",
    credentials.bearer ? `Bearer ${credentials.bearer}` : `Basic ${credentials.basic}`,
  );
  for (const [name, value] of Object.entries(actorHeaders)) {
    headers.set(name, value);
  }
  return headers;
}

/** 后端「access 过期」机器码：BFF 据此触发透明续期（见立项报告 §四）。 */
const TOKEN_EXPIRED_CODE = "TOKEN_EXPIRED";

/** 读响应体里的机器码；clone 以免消费调用方随后还要读的响应体。 */
async function peekResponseCode(response: Response): Promise<string | undefined> {
  try {
    const body = await response.clone().json() as { code?: unknown };
    return typeof body?.code === "string" ? body.code : undefined;
  } catch {
    return undefined;
  }
}

/** 清会话（fail-closed）。RSC 渲染期不允许写 cookie —— 失败仅告警，由后续请求重新判定。 */
async function discardSession(): Promise<void> {
  try {
    await deleteSession();
  } catch (error) {
    console.warn("Discard session failed outside a cookie-writable context", error);
  }
}

/**
 * 用 refresh 令牌换新令牌对（P0-2 子束 1 透明续期）。
 *
 * <p>三种结局严格区分（按后端的答复判定，不嗅探文案）：
 * - 成功 → 新令牌对（deviceId 沿用原绑定，后端按同一设备重签）；
 * - 后端<b>明确拒绝</b>（4xx，如 refresh 过期 / 设备不匹配）→ 清会话后抛
 *   {@link BackendSessionExpiredError}（fail-closed 回登录）；
 * - 后端 5xx / 传输失败 → 令牌可能仍然有效，<b>不</b>销毁会话，按既有上游故障
 *   语义上抛（503 / 502）——一次后端抖动不该把所有在线用户踢下线。
 */
async function refreshAuthTokens(auth: AuthTokens): Promise<AuthTokens> {
  const response = await fetchBackend(backendUrl("/api/auth/token/refresh"), {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({
      refreshToken: auth.refreshToken,
      ...(auth.deviceId ? { deviceId: auth.deviceId } : {}),
    }),
    cache: "no-store",
  });

  if (!response.ok) {
    if (response.status >= 500) {
      console.error("Backend token refresh failed", { status: response.status });
      throw new BackendResponseError(response.status, t("backendRequestFailed"));
    }
    console.warn("Backend token refresh rejected", { status: response.status });
    await discardSession();
    throw new BackendSessionExpiredError(t("sessionExpired"));
  }

  const body = await response.json().catch(() => null) as Partial<AuthTokens> | null;
  if (!body
    || typeof body.accessToken !== "string" || !body.accessToken
    || typeof body.refreshToken !== "string" || !body.refreshToken) {
    throw new BackendShapeError("/api/auth/token/refresh expected accessToken + refreshToken");
  }

  return {
    accessToken: body.accessToken,
    refreshToken: body.refreshToken,
    ...(auth.deviceId ? { deviceId: auth.deviceId } : {}),
  };
}

export async function backendAdminFetch(path: string, init?: RequestInit): Promise<Response> {
  // 不得回退到默认凭据：缺失即抛错，避免以 admin/admin 静默调用后端
  const username = requireAdminCredential(BACKEND_ADMIN_USERNAME, "BACKEND_ADMIN_USERNAME");
  const password = requireAdminCredential(BACKEND_ADMIN_PASSWORD, "BACKEND_ADMIN_PASSWORD");
  const basicToken = Buffer.from(`${username}:${password}`).toString("base64");
  const session = await getSession().catch(() => null);
  const actorHeaders: Record<string, string> = session
    ? {
        "X-LQEDU-Actor-User-Id": session.userId,
        ...(session.role ? { "X-LQEDU-Actor-Role": session.role } : {}),
      }
    : {};

  const send = (bearer?: string) => fetchBackend(backendUrl(path), {
    ...init,
    headers: buildBackendAdminHeaders(init?.headers, { basic: basicToken, bearer }, actorHeaders, init?.body),
    cache: "no-store",
  });
  const auth = session?.auth ?? null;

  // legacy（默认）或会话内没有令牌（部署前建立的旧会话 / 后端未签发）：逐字沿用旧路径
  // （Basic + 身份头），本批默认零行为变化。不做「bearer 下无令牌就提前拒绝」的特判 ——
  // 凭据是否够用由后端裁决，BFF 只负责搬运；后端拒绝会以 401 显式呈现，不会静默放行。
  if (backendAuthMode() === "legacy" || !auth) {
    return send();
  }

  const response = await send(auth.accessToken);

  // access 过期（401 + TOKEN_EXPIRED 机器码）→ 续期 → 原请求重试一次。
  // 判据必须是机器码：文案一变分支就静默失效，且失效方向是「把可续期的会话错报成失效」。
  // （重试重新走 init；当前全站请求体都是字符串或 FormData，可安全重发。）
  if (response.status !== 401 || (await peekResponseCode(response)) !== TOKEN_EXPIRED_CODE) {
    return response;
  }

  const refreshed = await refreshAuthTokens(auth);
  const persisted = await persistSessionAuthTokens(refreshed);
  if (!persisted) {
    // 新令牌本次请求仍可用；写不回 cookie 只影响后续请求（会再续期一次，本版 refresh 不轮换）。
    console.warn("Refreshed auth tokens were not persisted", { path });
  }
  return send(refreshed.accessToken);
}
