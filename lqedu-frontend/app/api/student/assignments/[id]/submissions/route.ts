import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.student");
const tc = getTranslations("Api.common");


type RouteContext = { params: Promise<{ id: string }> };

async function requireStudentSession() {
  const session = await getSession();
  if (!session || session.role !== "student" || !session.roles.includes("student")) {
    return null;
  }
  return session;
}

export const GET = withBff(async (_request: Request, context: RouteContext) => {
  const session = await requireStudentSession();
  if (!session) {
    return NextResponse.json({ message: tc("needStudent") }, { status: 403 });
  }
  const { id } = await context.params;
  return NextResponse.json(
    await backendAdminJson(`/api/admin/students/${session.userId}/assignments/${id}/submissions`)
  );
}, t("submissionsLoadFailed"));

export const POST = withBff(async (request: Request, context: RouteContext) => {
  const session = await requireStudentSession();
  if (!session) {
    return NextResponse.json({ message: tc("needStudent") }, { status: 403 });
  }
  const { id } = await context.params;
  const body = await request.json();
  return NextResponse.json(
    await backendAdminJson(`/api/admin/students/${session.userId}/assignments/${id}/submissions`, {
      method: "POST",
      body: JSON.stringify(body),
    })
  );
}, t("submissionCreateFailed"));
