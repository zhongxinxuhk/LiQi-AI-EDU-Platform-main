import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.teacher");
const tc = getTranslations("Api.common");

export const GET = withBff(async () => {
  const session = await getSession();
  if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
    return NextResponse.json({ message: tc("needTeacher") }, { status: 403 });
  }
  return NextResponse.json(
    await backendAdminJson(`/api/admin/teachers/${session.userId}/rag/bases`)
  );
}, t("ragBasesLoadFailed"));

export const POST = withBff(async (request: Request) => {
  const session = await getSession();
  if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
    return NextResponse.json({ message: tc("needTeacher") }, { status: 403 });
  }
  const body = await request.json();
  return NextResponse.json(
    await backendAdminJson(`/api/admin/teachers/${session.userId}/rag/bases`, {
      method: "POST",
      body: JSON.stringify(body),
    })
  );
}, t("ragBaseCreateFailed"));
