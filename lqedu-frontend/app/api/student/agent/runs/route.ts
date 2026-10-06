import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.student");
const tc = getTranslations("Api.common");


async function requireStudentSession() {
  const session = await getSession();
  if (!session || session.role !== "student" || !session.roles.includes("student")) {
    return null;
  }
  return session;
}

export const GET = withBff(async () => {
  const session = await requireStudentSession();
  if (!session) {
    return NextResponse.json({ message: tc("needStudent") }, { status: 403 });
  }
  return NextResponse.json(
    await backendAdminJson(`/api/admin/students/${session.userId}/agent/runs`)
  );
}, t("runsLoadFailed"));

export const POST = withBff(async (request: Request) => {
  const session = await requireStudentSession();
  if (!session) {
    return NextResponse.json({ message: tc("needStudent") }, { status: 403 });
  }
  const body = await request.json();
  return NextResponse.json(
    await backendAdminJson(`/api/admin/students/${session.userId}/agent/runs`, {
      method: "POST",
      body: JSON.stringify(body),
    })
  );
}, t("runFlowFailed"));
