import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.admin");

type RouteContext = { params: Promise<{ id: string }> };

export const POST = withBff(async (request: Request, context: RouteContext) => {
  await requireAdminSession();
  const { id } = await context.params;
  const body = await request.json();
  return NextResponse.json(
    await backendAdminJson(`/api/admin/courses/${id}/teachers`, {
      method: "POST",
      body: JSON.stringify(body),
    })
  );
}, t("courseAddTeachersFailed"));
