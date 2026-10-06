import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.admin");

type RouteContext = { params: Promise<{ id: string; action: string }> };

export const POST = withBff(async (_request: Request, context: RouteContext) => {
  await requireAdminSession();
  const { id, action } = await context.params;
  if (action !== "publish" && action !== "archive") {
    return NextResponse.json({ message: t("unsupportedAction") }, { status: 400 });
  }
  return NextResponse.json(
    await backendAdminJson(`/api/admin/experiment-templates/${id}/${action}`, { method: "POST" })
  );
}, t("experimentTemplateStatusUpdateFailed"));
