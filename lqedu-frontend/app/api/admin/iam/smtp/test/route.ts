import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";

export async function POST(request: Request) {
  try {
    await requireAdminSession();
    const body = await request.json() as { serverId?: string; testEmail?: string };
    return NextResponse.json(await backendAdminJson("/api/admin/iam/smtp/test", {
      method: "POST",
      body: JSON.stringify({ serverId: body.serverId, testEmail: body.testEmail }),
    }));
  } catch (error) {
    const message = error instanceof Error ? error.message : "测试发送失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}
