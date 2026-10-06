import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.student");
const tc = getTranslations("Api.common");


/**
 * 学生课表转发。
 *
 * <p>与其它学生维度 BFF 一致：后端路径 {@code /api/admin/students/{studentId}/schedule}
 * 里的 studentId 由会话身份填充，前端只能通过 {@code week} 控制周次过滤。
 * 不传 {@code week} 表示「全部周次」，由后端返回全部生效时段（后端不做教学周历推算）。
 */
export const GET = withBff(async (request: Request) => {
  const session = await getSession();
  if (!session || session.role !== "student" || !session.roles.includes("student")) {
    return NextResponse.json({ message: tc("needStudent") }, { status: 403 });
  }

  const week = new URL(request.url).searchParams.get("week");
  if (week !== null && !/^\d{1,2}$/.test(week)) {
    return NextResponse.json({ message: t("invalidWeekParam") }, { status: 400 });
  }

  const query = week === null ? "" : `?week=${week}`;
  return NextResponse.json(
    await backendAdminJson(`/api/admin/students/${session.userId}/schedule${query}`),
  );
}, t("scheduleLoadFailed"));
