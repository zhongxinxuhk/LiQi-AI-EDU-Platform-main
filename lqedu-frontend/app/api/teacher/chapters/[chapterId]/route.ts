import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";

type RouteContext = { params: Promise<{ chapterId: string }> };

export const PUT = withBff(async (request: Request, context: RouteContext) => {
  const session = await getSession();
  if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
    return NextResponse.json({ message: "需要教师权限。" }, { status: 403 });
  }
  const { chapterId } = await context.params;
  const body = await request.json();
  return NextResponse.json(
    await backendAdminJson(`/api/admin/teachers/${session.userId}/chapters/${chapterId}`, {
      method: "PUT",
      body: JSON.stringify(body),
    })
  );
}, "更新章节失败。");