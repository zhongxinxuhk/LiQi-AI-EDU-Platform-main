import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";

type RouteContext = { params: Promise<{ id: string; classId: string }> };

export const DELETE = withBff(async (_request: Request, context: RouteContext) => {
  await requireAdminSession();
  const { id, classId } = await context.params;
  return NextResponse.json(
    await backendAdminJson(`/api/admin/courses/${id}/classes/${classId}`, {
      method: "DELETE",
    })
  );
}, "解绑课程班级失败。");