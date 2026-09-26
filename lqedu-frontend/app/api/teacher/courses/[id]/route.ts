import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

type RouteContext = { params: Promise<{ id: string }> };

async function requireTeacherSession() {
  const session = await getSession();
  if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
    return null;
  }
  return session;
}

export async function GET(_request: Request, context: RouteContext) {
  try {
    const session = await requireTeacherSession();
    if (!session) {
      return NextResponse.json({ message: "需要教师权限。" }, { status: 403 });
    }
    const { id } = await context.params;
    return NextResponse.json(
      await backendAdminJson(`/api/admin/teachers/${session.userId}/courses/${id}`)
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取课程详情失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}

export async function PUT(request: Request, context: RouteContext) {
  try {
    const session = await requireTeacherSession();
    if (!session) {
      return NextResponse.json({ message: "需要教师权限。" }, { status: 403 });
    }
    const { id } = await context.params;
    const body = await request.json();
    return NextResponse.json(
      await backendAdminJson(`/api/admin/teachers/${session.userId}/courses/${id}`, {
        method: "PUT",
        body: JSON.stringify(body),
      })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "更新课程失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}