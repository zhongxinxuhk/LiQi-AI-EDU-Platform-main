import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";

type RouteContext = { params: Promise<{ id: string }> };

export const GET = withBff(async (_request: Request, context: RouteContext) => {
  const session = await getSession();
  if (!session || session.role !== "student" || !session.roles.includes("student")) {
    return NextResponse.json({ message: "需要学生权限。" }, { status: 403 });
  }
  const { id } = await context.params;
  return NextResponse.json(
    await backendAdminJson(`/api/admin/students/${session.userId}/courses/${id}/analytics`)
  );
}, "获取学习进度失败。");