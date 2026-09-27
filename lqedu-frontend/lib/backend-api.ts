import "server-only";
import { requiredEnv } from "@/lib/server-env";
import { getSession } from "@/lib/session";

const BACKEND_API_URL = process.env.BACKEND_API_URL;
const BACKEND_API_INTERNAL_URL = process.env.BACKEND_API_INTERNAL_URL;
const BACKEND_API_PUBLIC_URL = process.env.BACKEND_API_PUBLIC_URL;
const BACKEND_ADMIN_USERNAME = process.env.BACKEND_ADMIN_USERNAME;
const BACKEND_ADMIN_PASSWORD = process.env.BACKEND_ADMIN_PASSWORD;

/** 后端基址必须由环境变量提供，不得内置开发 / 生产默认地址。 */
function backendBaseUrl() {
  const candidates = process.env.NODE_ENV === "production"
    ? [BACKEND_API_PUBLIC_URL, BACKEND_API_URL, BACKEND_API_INTERNAL_URL]
    : [BACKEND_API_URL, BACKEND_API_INTERNAL_URL, BACKEND_API_PUBLIC_URL];

  const configured = candidates.find((value) => value && value.trim());
  if (!configured) {
    throw new Error(
      "Missing required frontend server environment variable: "
      + "BACKEND_API_URL / BACKEND_API_INTERNAL_URL / BACKEND_API_PUBLIC_URL",
    );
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

    const message = typeof body.message === "string"
      ? body.message
      : `后端服务请求失败（HTTP ${response.status}）。`;
    throw new Error(message);
  }

  return body as T;
}

export async function backendJson<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(backendUrl(path), {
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
  const username = requiredEnv(BACKEND_ADMIN_USERNAME, "BACKEND_ADMIN_USERNAME");
  const password = requiredEnv(BACKEND_ADMIN_PASSWORD, "BACKEND_ADMIN_PASSWORD");
  const token = Buffer.from(`${username}:${password}`).toString("base64");
  const session = await getSession().catch(() => null);
  const actorHeaders = session
    ? {
        "X-LQEDU-Actor-User-Id": session.userId,
        ...(session.role ? { "X-LQEDU-Actor-Role": session.role } : {}),
      }
    : {};

  return fetch(backendUrl(path), {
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
