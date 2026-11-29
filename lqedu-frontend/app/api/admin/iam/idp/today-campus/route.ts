import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";

export async function GET() {
  try {
    await requireAdminSession();
    return NextResponse.json(await backendAdminJson("/api/admin/iam/idp/today-campus"));
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取今日校园配置失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}

export async function PUT(request: Request) {
  try {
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
  } catch (error) {
    const message = error instanceof Error ? error.message : "保存今日校园配置失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}
