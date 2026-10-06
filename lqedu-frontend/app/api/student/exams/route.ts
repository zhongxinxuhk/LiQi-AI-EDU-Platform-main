import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { withBff, requireRole } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.student");

/**
 * 学生考试列表转发。
 *
 * <p>后端路径 {@code /api/admin/students/{studentId}/exams} 里的 studentId
 * 由会话身份填充（学生之间不可互看考试），前端不传任何查询参数；
 * 可见性与学生视角状态全部由后端按「课程 ↔ 班级」绑定与时间窗推导。
 */
export const GET = withBff(async () => {
  const session = await requireRole("student");
  return NextResponse.json(
    await backendAdminJson(`/api/admin/students/${session.userId}/exams`),
  );
}, t("examsLoadFailed"));
