import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.teacher");
const tc = getTranslations("Api.common");

export const POST = withBff(async (
  request: Request,
  { params }: { params: Promise<{ id: string; studentId: string }> }
) => {
  const session = await getSession();
  if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
    return NextResponse.json({ message: tc("needTeacher") }, { status: 403 });
  }
  const { id, studentId } = await params;
  const body = await request.json();
  return NextResponse.json(await backendAdminJson(`/api/admin/academic/classes/${id}/students/${studentId}/approve-join`, {
    method: "POST",
    body: JSON.stringify({
      operatorId: session.userId,
      responseMessage: body.responseMessage,
    }),
  }));
}, t("approveJoinFailed"));
