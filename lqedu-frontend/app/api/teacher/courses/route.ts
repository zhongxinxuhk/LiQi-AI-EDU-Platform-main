import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function GET() {
  try {
    const session = await getSession();
    if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
      return NextResponse.json({ message: "需要教师权限。" }, { status: 403 });
    }
    return NextResponse.json(
      await backendAdminJson(`/api/admin/teachers/${session.userId}/courses`)
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取课程列表失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}