import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.teacher");
const tc = getTranslations("Api.common");

async function requireTeacherSession() {
  const session = await getSession();
  if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
    return null;
  }
  return session;
}

export const GET = withBff(async (request: Request) => {
  const session = await requireTeacherSession();
  if (!session) {
    return NextResponse.json({ message: tc("needTeacher") }, { status: 403 });
  }
  const url = new URL(request.url);
  const params = new URLSearchParams();
  for (const key of ["courseId", "status", "page", "pageSize"]) {
    const value = url.searchParams.get(key);
    if (value) params.set(key, value);
  }
  const query = params.toString();
  return NextResponse.json(
    await backendAdminJson(
      `/api/admin/teachers/${session.userId}/experiment-templates${query ? `?${query}` : ""}`
    )
  );
}, t("experimentTemplatesLoadFailed"));

export const POST = withBff(async (request: Request) => {
  const session = await requireTeacherSession();
  if (!session) {
    return NextResponse.json({ message: tc("needTeacher") }, { status: 403 });
  }
  const body = await request.json();
  return NextResponse.json(
    await backendAdminJson(`/api/admin/teachers/${session.userId}/experiment-templates`, {
      method: "POST",
      body: JSON.stringify(body),
    })
  );
}, t("experimentTemplateCreateFailed"));
