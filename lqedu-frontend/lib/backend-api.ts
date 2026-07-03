import "server-only";

const DEFAULT_BACKEND_URL = "http://127.0.0.1:8080";

export function backendUrl(path: string) {
  const base = process.env.BACKEND_API_URL ?? process.env.NEXT_PUBLIC_BACKEND_API_URL ?? DEFAULT_BACKEND_URL;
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
  const username = process.env.BACKEND_ADMIN_USERNAME ?? "admin";
  const password = process.env.BACKEND_ADMIN_PASSWORD ?? "admin";
  const token = Buffer.from(`${username}:${password}`).toString("base64");

  return backendJson<T>(path, {
    ...init,
    headers: {
      Authorization: `Basic ${token}`,
      ...init?.headers,
    },
  });
}
