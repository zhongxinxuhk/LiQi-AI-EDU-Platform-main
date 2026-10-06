import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { withBff, requireRole } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.student");

/**
 * 学生竞赛列表转发。
 *
 * <p>后端路径 {@code /api/admin/students/{studentId}/competitions} 里的 studentId
 * 由会话身份填充（学生之间不可互看报名态）；竞赛为校级活动，无班级维度，
 * 可见集合与排序全部由后端决定，前端不传任何查询参数。
 */
export const GET = withBff(async () => {
  const session = await requireRole("student");
  return NextResponse.json(
    await backendAdminJson(`/api/admin/students/${session.userId}/competitions`),
  );
}, t("competitionsLoadFailed"));
