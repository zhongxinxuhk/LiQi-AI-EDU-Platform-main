import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.admin");

type RouteContext = { params: Promise<{ id: string }> };

export const POST = withBff(async (_request: Request, context: RouteContext) => {
  await requireAdminSession();
  const { id } = await context.params;
  return NextResponse.json(
    await backendAdminJson(`/api/admin/alerts/${id}/acknowledge`, { method: "POST" })
  );
}, t("alertAcknowledgeFailed"));
