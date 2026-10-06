import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.admin");

export const GET = withBff(async () => {
  await requireAdminSession();
  return NextResponse.json(await backendAdminJson("/api/admin/iam/idp/feishu"));
}, t("feishuIdpLoadFailed"));

export const PUT = withBff(async (request: Request) => {
  await requireAdminSession();
  const body = await request.json();
  const payload = {
    enabled: body.enabled,
    appId: body.appId,
    appSecret: body.appSecret,
    redirectUri: body.redirectUri,
  };
  return NextResponse.json(await backendAdminJson("/api/admin/iam/idp/feishu", {
    method: "PUT",
    body: JSON.stringify(payload),
  }));
}, t("feishuIdpSaveFailed"));
