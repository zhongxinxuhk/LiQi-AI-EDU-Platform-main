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

export const GET = withBff(async (request: Request, context: RouteContext) => {
  const session = await requireTeacherSession();
  if (!session) {
    return NextResponse.json({ message: tc("needTeacher") }, { status: 403 });
  }
  const { id } = await context.params;
  const url = new URL(request.url);
  const params = new URLSearchParams();
  for (const key of ["q", "status", "page", "pageSize"]) {
    const value = url.searchParams.get(key);
    if (value) params.set(key, value);
  }
  const query = params.toString();
  return NextResponse.json(
    await backendAdminJson(
      `/api/admin/teachers/${session.userId}/classes/${id}/students${query ? `?${query}` : ""}`
    )
  );
}, t("studentsLoadFailed"));

export const POST = withBff(async (request: Request, context: RouteContext) => {
  const session = await requireTeacherSession();
  if (!session) {
    return NextResponse.json({ message: tc("needTeacher") }, { status: 403 });
  }
  const { id } = await context.params;
  const body = await request.json();
  return NextResponse.json(
    await backendAdminJson(`/api/admin/teachers/${session.userId}/classes/${id}/students`, {
      method: "POST",
      body: JSON.stringify({ userIds: body.userIds ?? [] }),
    })
  );
}, t("inviteStudentFailed"));
