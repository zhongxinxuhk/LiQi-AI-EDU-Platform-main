import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";

type RouteContext = { params: Promise<{ id: string }> };

export const POST = withBff(async (_request: Request, context: RouteContext) => {
  await requireAdminSession();
  const { id } = await context.params;
  return NextResponse.json(
    await backendAdminJson(`/api/admin/courses/${id}/archive`, { method: "POST" })
  );
}, "归档课程失败。");