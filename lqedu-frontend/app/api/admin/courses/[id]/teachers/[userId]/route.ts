import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";

type RouteContext = { params: Promise<{ id: string; userId: string }> };

export const DELETE = withBff(async (_request: Request, context: RouteContext) => {
  await requireAdminSession();
  const { id, userId } = await context.params;
  return NextResponse.json(
    await backendAdminJson(`/api/admin/courses/${id}/teachers/${userId}`, {
      method: "DELETE",
    })
  );
}, "移除课程教师失败。");