import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";

async function requireStudentSession() {
  const session = await getSession();
  if (!session || session.role !== "student" || !session.roles.includes("student")) {
    return null;
  }
  return session;
}

export const GET = withBff(async () => {
  const session = await requireStudentSession();
  if (!session) {
    return NextResponse.json({ message: "需要学生权限。" }, { status: 403 });
  }
  return NextResponse.json(
    await backendAdminJson(`/api/admin/students/${session.userId}/agent/runs`)
  );
}, "获取运行记录失败。");

export const POST = withBff(async (request: Request) => {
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
}, "运行流程失败。");