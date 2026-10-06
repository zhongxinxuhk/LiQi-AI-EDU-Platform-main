import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { withBff, requireRole } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.student");

/**
 * 学生申请列表转发。
 *
 * <p>后端路径 {@code /api/admin/students/{studentId}/applications} 里的 studentId
 * 由会话身份填充（申请是学生本人数据，学生之间不可互看）；返回顺序由后端决定，
 * 前端不传任何查询参数。
 */
export const GET = withBff(async () => {
  const session = await requireRole("student");
  return NextResponse.json(
    await backendAdminJson(`/api/admin/students/${session.userId}/applications`),
  );
}, t("applicationsLoadFailed"));
