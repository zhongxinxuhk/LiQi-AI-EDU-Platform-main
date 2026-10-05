import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";

export const GET = withBff(async (request: Request) => {
  await requireAdminSession();
  const url = new URL(request.url);
  const params = new URLSearchParams();
  for (const key of ["courseId", "status", "page", "pageSize"]) {
    const value = url.searchParams.get(key);
    if (value) params.set(key, value);
  }
  const query = params.toString();
  return NextResponse.json(
    await backendAdminJson(`/api/admin/experiment-templates${query ? `?${query}` : ""}`)
  );
}, "获取实验模板失败。");

export const POST = withBff(async (request: Request) => {
  const session = await requireAdminSession();
  const body = await request.json();
  return NextResponse.json(
    await backendAdminJson("/api/admin/experiment-templates", {
      method: "POST",
      body: JSON.stringify(body),
      headers: { "X-LQEDU-Actor-User-Id": session.userId },
    })
  );
}, "创建实验模板失败。");
