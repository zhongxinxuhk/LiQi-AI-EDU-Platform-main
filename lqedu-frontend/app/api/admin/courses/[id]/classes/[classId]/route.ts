import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.admin");

type RouteContext = { params: Promise<{ id: string; classId: string }> };

export const DELETE = withBff(async (_request: Request, context: RouteContext) => {
  await requireAdminSession();
  const { id, classId } = await context.params;
  return NextResponse.json(
    await backendAdminJson(`/api/admin/courses/${id}/classes/${classId}`, {
      method: "DELETE",
    })
  );
}, t("courseUnbindClassFailed"));
