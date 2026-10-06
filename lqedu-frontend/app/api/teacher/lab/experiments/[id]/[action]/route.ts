import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.teacher");
const tc = getTranslations("Api.common");

type RouteContext = { params: Promise<{ id: string; action: string }> };

export const POST = withBff(async (_request: Request, context: RouteContext) => {
  const session = await getSession();
  if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
    return NextResponse.json({ message: tc("needTeacher") }, { status: 403 });
  }
  const { id, action } = await context.params;
  if (action !== "publish" && action !== "archive") {
    return NextResponse.json({ message: t("unsupportedAction") }, { status: 400 });
  }
  return NextResponse.json(
    await backendAdminJson(
      `/api/admin/teachers/${session.userId}/experiment-templates/${id}/${action}`,
      { method: "POST" }
    )
  );
}, t("experimentTemplateStatusUpdateFailed"));
