import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";

type RouteContext = { params: Promise<{ id: string; classId: string }> };

export const DELETE = withBff(async (_request: Request, context: RouteContext) => {
  const session = await getSession();
  if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
    return NextResponse.json({ message: "需要教师权限。" }, { status: 403 });
  }
  const { id, classId } = await context.params;
  return NextResponse.json(
    await backendAdminJson(
      `/api/admin/teachers/${session.userId}/courses/${id}/classes/${classId}`,
      { method: "DELETE" }
    )
  );
}, "解绑课程班级失败。");