import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";

export const GET = withBff(async (request: Request) => {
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
}, "获取审计日志失败。");
