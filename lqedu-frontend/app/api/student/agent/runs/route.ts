import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

async function requireStudentSession() {
  const session = await getSession();
  if (!session || session.role !== "student" || !session.roles.includes("student")) {
    return null;
  }
  return session;
}

export async function GET() {
  try {
    const session = await requireStudentSession();
    if (!session) {
      return NextResponse.json({ message: "需要学生权限。" }, { status: 403 });
    }
    return NextResponse.json(
      await backendAdminJson(`/api/admin/students/${session.userId}/agent/runs`)
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取运行记录失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}

export async function POST(request: Request) {
  try {
    const session = await requireStudentSession();
    if (!session) {
      return NextResponse.json({ message: "需要学生权限。" }, { status: 403 });
    }
    const body = await request.json();
    return NextResponse.json(
      await backendAdminJson(`/api/admin/students/${session.userId}/agent/runs`, {
        method: "POST",
        body: JSON.stringify(body),
      })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "运行流程失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}