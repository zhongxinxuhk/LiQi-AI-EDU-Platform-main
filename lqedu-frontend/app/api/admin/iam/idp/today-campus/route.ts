import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.admin");

export const GET = withBff(async () => {
  await requireAdminSession();
  return NextResponse.json(await backendAdminJson("/api/admin/iam/idp/today-campus"));
}, t("todayCampusIdpLoadFailed"));

export const PUT = withBff(async (request: Request) => {
  await requireAdminSession();
  const body = await request.json();
  const payload = {
    enabled: body.enabled,
    appId: body.appId,
    appSecret: body.appSecret,
    scopes: body.scopes,
    redirectUri: body.redirectUri,
  };
  return NextResponse.json(await backendAdminJson("/api/admin/iam/idp/today-campus", {
    method: "PUT",
    body: JSON.stringify(payload),
  }));
}, t("todayCampusIdpSaveFailed"));
