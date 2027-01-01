import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";

export async function GET(request: Request) {
  try {
    await requireAdminSession();
    const url = new URL(request.url);
    const params = new URLSearchParams();
    for (const key of ["type", "actorUserId", "q", "page", "pageSize"]) {
      const value = url.searchParams.get(key);
      if (value) {
        params.set(key, value);
      }
    }
    const query = params.toString();
    return NextResponse.json(await backendAdminJson(`/api/admin/audit/logs${query ? `?${query}` : ""}`));
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取审计日志失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}
