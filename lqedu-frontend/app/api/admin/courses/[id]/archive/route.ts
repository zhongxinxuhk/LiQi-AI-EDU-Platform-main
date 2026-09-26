import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";

type RouteContext = { params: Promise<{ id: string }> };

export async function POST(_request: Request, context: RouteContext) {
  try {
    await requireAdminSession();
    const { id } = await context.params;
    return NextResponse.json(
      await backendAdminJson(`/api/admin/courses/${id}/archive`, { method: "POST" })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "归档课程失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}