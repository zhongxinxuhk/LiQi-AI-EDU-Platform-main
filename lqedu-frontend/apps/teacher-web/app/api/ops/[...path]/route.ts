import { NextResponse } from "next/server";
import { backendAdminFetch, backendUrl } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { getSession } from "@/lib/session";

type RouteContext = {
  params: Promise<{ path: string[] }>;
};

function isUserAccessible(method: string, subPath: string): boolean {
  if (subPath.startsWith("public/")) return true;
  if (subPath === "preferences/me" || subPath.startsWith("preferences/me/")) return true;
  if (method === "GET" && subPath === "tickets/mine") return true;
  if (method === "POST" && subPath === "tickets") return true;
  if (method === "POST" && /^tickets\/[^/]+\/reply$/.test(subPath)) return true;
  if (method === "GET" && /^tickets\/[^/]+$/.test(subPath)) return true;
  return false;
}

async function handle(request: Request, context: RouteContext) {
  try {
    const { path } = await context.params;
    const subPath = (path ?? []).join("/");
    const url = new URL(request.url);
    const query = url.search || "";
    const targetPath = `/api/ops/${subPath}${query}`;

    const session = await getSession();
    if (!session) {
      return NextResponse.json({ message: "请先登录。" }, { status: 401 });
    }

    const userAllowed = isUserAccessible(request.method, subPath);
    if (!userAllowed) {
      await requireAdminSession();
    }

    const bodyText =
      request.method === "GET" || request.method === "HEAD"
        ? undefined
        : await request.text();

    const extraHeaders: Record<string, string> = {
      "Content-Type": "application/json",
      "X-LQEdu-User-Id": session.userId,
      "X-LQEdu-Role": (session.role || "student").toUpperCase(),
      "X-LQEdu-Username": session.userId,
    };

    const upstream = userAllowed
      ? await fetch(backendUrl(targetPath), {
          method: request.method,
          headers: extraHeaders,
          body: bodyText && bodyText.length > 0 ? bodyText : undefined,
          cache: "no-store",
        })
      : await backendAdminFetch(targetPath, {
          method: request.method,
          headers: extraHeaders,
          body: bodyText && bodyText.length > 0 ? bodyText : undefined,
        });

    const text = await upstream.text();
    let payload: unknown = {};
    try {
      payload = text ? JSON.parse(text) : {};
    } catch {
      payload = { message: text };
    }
    return NextResponse.json(payload, { status: upstream.status });
  } catch (error) {
    const message = error instanceof Error ? error.message : "运营中后台请求失败。";
    const status = message.includes("管理员") ? 403 : 500;
    return NextResponse.json({ message }, { status });
  }
}

export const GET = handle;
export const POST = handle;
export const PUT = handle;
export const DELETE = handle;
