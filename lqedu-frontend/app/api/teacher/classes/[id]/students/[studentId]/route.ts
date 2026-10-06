import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.teacher");
const tc = getTranslations("Api.common");

type RouteContext = { params: Promise<{ id: string; studentId: string }> };

export const DELETE = withBff(async (_request: Request, context: RouteContext) => {
  const session = await getSession();
  if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
    return NextResponse.json({ message: tc("needTeacher") }, { status: 403 });
  }
  const { id, studentId } = await context.params;
  return NextResponse.json(
    await backendAdminJson(
      `/api/admin/teachers/${session.userId}/classes/${id}/students/${studentId}`,
      { method: "DELETE" }
    )
  );
}, t("removeStudentFailed"));
