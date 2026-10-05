import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";

type RouteContext = { params: Promise<{ chapterId: string }> };

export const POST = withBff(async (_request: Request, context: RouteContext) => {
  const session = await getSession();
  if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
    return NextResponse.json({ message: "需要教师权限。" }, { status: 403 });
  }
  const { chapterId } = await context.params;
  return NextResponse.json(
    await backendAdminJson(`/api/admin/teachers/${session.userId}/chapters/${chapterId}/archive`, {
      method: "POST",
    })
  );
}, "归档章节失败。");