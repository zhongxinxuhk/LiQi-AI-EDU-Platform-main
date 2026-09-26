import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function GET() {
  try {
    const session = await getSession();
    if (!session || session.role !== "student" || !session.roles.includes("student")) {
      return NextResponse.json({ message: "需要学生权限。" }, { status: 403 });
    }
    return NextResponse.json(
      await backendAdminJson(`/api/admin/students/${session.userId}/notifications/unread-count`)
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取未读数失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}