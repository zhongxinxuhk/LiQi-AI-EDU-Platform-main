import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";

export const GET = withBff(async (request: Request) => {
  const session = await getSession();
  if (!session) {
    return NextResponse.json({ message: "未登录。" }, { status: 401 });
  }
  const url = new URL(request.url);
  const params = new URLSearchParams({ actorUserId: session.userId });
  for (const key of ["type", "q", "page", "pageSize"]) {
    const value = url.searchParams.get(key);
    if (value) {
      params.set(key, value);
    }
  }
  return NextResponse.json(await backendAdminJson(`/api/admin/audit/logs?${params.toString()}`));
}, "获取我的审计日志失败。");
