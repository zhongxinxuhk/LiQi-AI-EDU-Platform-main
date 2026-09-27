import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

/**
 * 教师教学工作台聚合转发。
 *
 * <p>对应方案文档 §4.1「教师·教学工作台」新增聚合接口。后端路径为
 * {@code /api/admin/teachers/{teacherId}/dashboard}，但 BFF 不接收前端传入的
 * teacherId，而是<b>强制取当前会话的 userId</b>——与
 * {@code app/api/teacher/courses/route.ts} 的既有约定一致，
 * 从根上消除「改 URL 就能看别人工作台」的越权面。
 */
export async function GET() {
  try {
    const session = await getSession();
    if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
      return NextResponse.json({ message: "需要教师权限。" }, { status: 403 });
    }
    return NextResponse.json(
      await backendAdminJson(`/api/admin/teachers/${session.userId}/dashboard`),
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取教学工作台数据失败。";
    return NextResponse.json({ message }, { status: message.includes("教师") ? 403 : 400 });
  }
}
