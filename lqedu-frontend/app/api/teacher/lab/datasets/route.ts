import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

async function requireTeacherSession() {
  const session = await getSession();
  if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
    return null;
  }
  return session;
}

export async function GET(request: Request) {
  try {
    const session = await requireTeacherSession();
    if (!session) {
      return NextResponse.json({ message: "需要教师权限。" }, { status: 403 });
    }
    const url = new URL(request.url);
    const courseId = url.searchParams.get("courseId");
    return NextResponse.json(
      await backendAdminJson(`/api/admin/datasets${courseId ? `?courseId=${courseId}` : ""}`)
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取数据集列表失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}

export async function POST(request: Request) {
  try {
    const session = await requireTeacherSession();
    if (!session) {
      return NextResponse.json({ message: "需要教师权限。" }, { status: 403 });
    }
    const body = await request.json();
    return NextResponse.json(
      await backendAdminJson(`/api/admin/teachers/${session.userId}/datasets`, {
        method: "POST",
        body: JSON.stringify(body),
      })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "创建数据集失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}