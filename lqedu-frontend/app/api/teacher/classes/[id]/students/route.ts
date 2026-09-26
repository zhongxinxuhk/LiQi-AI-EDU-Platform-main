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

export async function GET(request: Request, context: RouteContext) {
  try {
    const session = await requireTeacherSession();
    if (!session) {
      return NextResponse.json({ message: "需要教师权限。" }, { status: 403 });
    }
    const { id } = await context.params;
    const url = new URL(request.url);
    const params = new URLSearchParams();
    for (const key of ["q", "status", "page", "pageSize"]) {
      const value = url.searchParams.get(key);
      if (value) params.set(key, value);
    }
    const query = params.toString();
    return NextResponse.json(
      await backendAdminJson(
        `/api/admin/teachers/${session.userId}/classes/${id}/students${query ? `?${query}` : ""}`
      )
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取学生名单失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}

export async function POST(request: Request, context: RouteContext) {
  try {
    const session = await requireTeacherSession();
    if (!session) {
      return NextResponse.json({ message: "需要教师权限。" }, { status: 403 });
    }
    const { id } = await context.params;
    const body = await request.json();
    return NextResponse.json(
      await backendAdminJson(`/api/admin/teachers/${session.userId}/classes/${id}/students`, {
        method: "POST",
        body: JSON.stringify({ userIds: body.userIds ?? [] }),
      })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "邀请学生失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}