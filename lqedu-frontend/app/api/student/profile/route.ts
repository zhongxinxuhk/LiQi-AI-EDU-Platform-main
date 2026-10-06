import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.student");
const tc = getTranslations("Api.common");


/**
 * 学生学业档案转发。
 *
 * <p>与其它学生维度 BFF 一致：后端路径 {@code /api/admin/students/{studentId}/profile/summary}
 * 里的 studentId <b>由会话身份填充</b>，前端无法指定要查看谁的成绩 —— 否则就是水平越权。
 * 本接口不接受任何查询参数：成绩聚合与学习轨迹的所有过滤维度都由后端决定。
 */
export const GET = withBff(async () => {
  const session = await getSession();
  if (!session || session.role !== "student" || !session.roles.includes("student")) {
    return NextResponse.json({ message: tc("needStudent") }, { status: 403 });
  }

  return NextResponse.json(
    await backendAdminJson(`/api/admin/students/${session.userId}/profile/summary`),
  );
}, t("profileLoadFailed"));
