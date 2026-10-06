import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.teacher");
const tc = getTranslations("Api.common");

type RouteContext = { params: Promise<{ id: string }> };

async function requireTeacherSession() {
  const session = await getSession();
  if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
    return null;
  }
  return session;
}

export const GET = withBff(async (_request: Request, context: RouteContext) => {
  const session = await requireTeacherSession();
  if (!session) {
    return NextResponse.json({ message: tc("needTeacher") }, { status: 403 });
  }
  const { id } = await context.params;
  return NextResponse.json(
    await backendAdminJson(`/api/admin/teachers/${session.userId}/courses/${id}`)
  );
}, t("courseLoadFailed"));

export const PUT = withBff(async (request: Request, context: RouteContext) => {
  const session = await requireTeacherSession();
  if (!session) {
    return NextResponse.json({ message: tc("needTeacher") }, { status: 403 });
  }
  const { id } = await context.params;
  const body = await request.json();
  return NextResponse.json(
    await backendAdminJson(`/api/admin/teachers/${session.userId}/courses/${id}`, {
      method: "PUT",
      body: JSON.stringify(body),
    })
  );
}, t("courseUpdateFailed"));
