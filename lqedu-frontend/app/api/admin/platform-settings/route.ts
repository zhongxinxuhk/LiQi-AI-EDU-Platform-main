import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.admin");

export const GET = withBff(async () => {
  await requireAdminSession();
  return NextResponse.json(await backendAdminJson("/api/admin/platform-settings"));
}, t("platformSettingsLoadFailed"));

export const PUT = withBff(async (request: Request) => {
  await requireAdminSession();
  const body = await request.json();
  const payload = {
    basic: body.basic,
    notifications: body.notifications,
    security: body.security,
    appearance: body.appearance,
  };
  return NextResponse.json(await backendAdminJson("/api/admin/platform-settings", {
    method: "PUT",
    body: JSON.stringify(payload),
  }));
}, t("platformSettingsSaveFailed"));
