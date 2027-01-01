import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";

export async function GET() {
  try {
    await requireAdminSession();
    return NextResponse.json(await backendAdminJson("/api/admin/iam/idp/feishu"));
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取飞书配置失败。";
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
      redirectUri: body.redirectUri,
    };
    return NextResponse.json(await backendAdminJson("/api/admin/iam/idp/feishu", {
      method: "PUT",
      body: JSON.stringify(payload),
    }));
  } catch (error) {
    const message = error instanceof Error ? error.message : "保存飞书配置失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}
