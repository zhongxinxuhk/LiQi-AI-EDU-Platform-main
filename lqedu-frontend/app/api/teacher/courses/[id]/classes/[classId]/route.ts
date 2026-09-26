import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

type RouteContext = { params: Promise<{ id: string; classId: string }> };

export async function DELETE(_request: Request, context: RouteContext) {
  try {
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
  } catch (error) {
    const message = error instanceof Error ? error.message : "解绑课程班级失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}