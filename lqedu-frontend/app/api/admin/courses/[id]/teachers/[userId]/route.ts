import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";

type RouteContext = { params: Promise<{ id: string; userId: string }> };

export async function DELETE(_request: Request, context: RouteContext) {
  try {
    await requireAdminSession();
    const { id, userId } = await context.params;
    return NextResponse.json(
      await backendAdminJson(`/api/admin/courses/${id}/teachers/${userId}`, {
        method: "DELETE",
      })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "移除课程教师失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}