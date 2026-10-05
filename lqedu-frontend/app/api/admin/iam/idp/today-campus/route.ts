import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";

export const GET = withBff(async () => {
  await requireAdminSession();
  return NextResponse.json(await backendAdminJson("/api/admin/iam/idp/today-campus"));
}, "获取今日校园配置失败。");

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
}, "保存今日校园配置失败。");
