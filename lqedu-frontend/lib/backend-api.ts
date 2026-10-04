import "server-only";
import { getSession } from "@/lib/session";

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
    super("后端服务暂时不可用，请稍后重试。");
    this.name = "BackendUnavailableError";
    this.detail = detail;
  }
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
    // ⚠️ 措辞注意：全站有 47 处 BFF 用 `message.includes("管理员")` 决定 403/400，
    // 这里刻意避开「管理员」三字，否则「服务端配置缺失」会被误报成「权限不足」。
    throw new Error("服务端未配置后端管理凭据，请联系运维。");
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
    throw new Error("服务端未配置后端服务地址，请联系运维。");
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
      ? "后端服务处理请求时出错，请稍后重试。"
      : typeof body.message === "string"
        ? body.message
        : `后端服务请求失败（HTTP ${response.status}）。`;
    throw new Error(message);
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

export async function backendAdminFetch(path: string, init?: RequestInit): Promise<Response> {
  // 不得回退到默认凭据：缺失即抛错，避免以 admin/admin 静默调用后端
  const username = requireAdminCredential(BACKEND_ADMIN_USERNAME, "BACKEND_ADMIN_USERNAME");
  const password = requireAdminCredential(BACKEND_ADMIN_PASSWORD, "BACKEND_ADMIN_PASSWORD");
  const token = Buffer.from(`${username}:${password}`).toString("base64");
  const session = await getSession().catch(() => null);
  const actorHeaders = session
    ? {
        "X-LQEDU-Actor-User-Id": session.userId,
        ...(session.role ? { "X-LQEDU-Actor-Role": session.role } : {}),
      }
    : {};

  return fetchBackend(backendUrl(path), {
    ...init,
    headers: {
      "Content-Type": "application/json",
      Authorization: `Basic ${token}`,
      ...actorHeaders,
      ...init?.headers,
    },
    cache: "no-store",
  });
}
