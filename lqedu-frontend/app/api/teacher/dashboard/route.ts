import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireRole, withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.teacher");

/**
 * 教师教学工作台聚合转发。
 *
 * <p>对应方案文档 §4.1「教师·教学工作台」新增聚合接口。后端路径为
 * {@code /api/admin/teachers/{teacherId}/dashboard}，但 BFF 不接收前端传入的
 * teacherId，而是<b>强制取当前会话的 userId</b>——与
 * {@code app/api/teacher/courses/route.ts} 的既有约定一致，
 * 从根上消除「改 URL 就能看别人工作台」的越权面。
 */
export const GET = withBff(async () => {
  const session = await requireRole("teacher");
  return NextResponse.json(
    await backendAdminJson(`/api/admin/teachers/${session.userId}/dashboard`),
  );
}, t("dashboardLoadFailed"));
