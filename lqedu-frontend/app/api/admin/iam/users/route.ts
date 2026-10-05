import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { adminActorHeaders, requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";

export const GET = withBff(async (request: Request) => {
  await requireAdminSession();
  const url = new URL(request.url);
  const params = new URLSearchParams();
  for (const key of ["q", "qType", "role", "status", "unit", "collegeName", "majorName", "page", "pageSize"]) {
    const value = url.searchParams.get(key);
    if (value) {
      params.set(key, value);
    }
  }
  const query = params.toString();
  return NextResponse.json(await backendAdminJson(`/api/admin/iam/users${query ? `?${query}` : ""}`));
}, "获取用户列表失败。");

export const DELETE = withBff(async (request: Request) => {
  const session = await requireAdminSession();
  const body = await request.json();
  await backendAdminJson("/api/admin/iam/users", {
    method: "DELETE",
    headers: adminActorHeaders(session.userId),
    body: JSON.stringify(body),
  });
  return new NextResponse(null, { status: 204 });
}, "删除用户失败。");

export const POST = withBff(async (request: Request) => {
  await requireAdminSession();
  const body = await request.json();
  return NextResponse.json(await backendAdminJson("/api/admin/iam/users", {
    method: "POST",
    body: JSON.stringify(body),
  }));
}, "创建用户失败。");
