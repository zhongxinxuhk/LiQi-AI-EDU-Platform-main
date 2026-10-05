import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";

type RouteContext = { params: Promise<{ id: string }> };

export const GET = withBff(async (_request: Request, context: RouteContext) => {
  await requireAdminSession();
  const { id } = await context.params;
  return NextResponse.json(await backendAdminJson(`/api/admin/courses/${id}`));
}, "获取课程详情失败。");

export const PUT = withBff(async (request: Request, context: RouteContext) => {
  await requireAdminSession();
  const { id } = await context.params;
  const body = await request.json();
  return NextResponse.json(
    await backendAdminJson(`/api/admin/courses/${id}`, {
      method: "PUT",
      body: JSON.stringify(body),
    })
  );
}, "更新课程失败。");