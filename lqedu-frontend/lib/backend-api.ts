import "server-only";

const DEV_BACKEND_API_URL = "http://127.0.0.1:8080";
const PROD_BACKEND_API_URL = "https://edu-api.sec.hn.cn";

function backendBaseUrl() {
  const configured = process.env.BACKEND_API_URL
    ?? (process.env.NODE_ENV === "production"
      ? process.env.BACKEND_API_PUBLIC_URL
      : process.env.BACKEND_API_INTERNAL_URL);

  return configured ?? (process.env.NODE_ENV === "production" ? PROD_BACKEND_API_URL : DEV_BACKEND_API_URL);
}

function serverEnv(name: string, developmentFallback: string) {
  const value = process.env[name];
  if (value) {
    return value;
  }
  if (process.env.NODE_ENV === "production") {
    throw new Error(`Missing required frontend server environment variable: ${name}`);
  }
  return developmentFallback;
}

export function backendUrl(path: string) {
  const base = backendBaseUrl();
  return new URL(path, base).toString();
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
  const body = await response.json().catch(() => ({}));

  if (!response.ok) {
    const message = typeof body.message === "string" ? body.message : "后端服务请求失败。";
    throw new Error(message);
  }

  return body as T;
}

export async function backendAdminJson<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await backendAdminFetch(path, init);
  const body = await response.json().catch(() => ({}));

  if (!response.ok) {
    const message = typeof body.message === "string" ? body.message : "后端服务请求失败。";
    throw new Error(message);
  }

  return body as T;
}

export async function backendAdminFetch(path: string, init?: RequestInit): Promise<Response> {
  const username = serverEnv("BACKEND_ADMIN_USERNAME", "admin");
  const password = serverEnv("BACKEND_ADMIN_PASSWORD", "admin");
  const token = Buffer.from(`${username}:${password}`).toString("base64");

  return fetch(backendUrl(path), {
    ...init,
    headers: {
      "Content-Type": "application/json",
      Authorization: `Basic ${token}`,
      ...init?.headers,
    },
    cache: "no-store",
  });
}
