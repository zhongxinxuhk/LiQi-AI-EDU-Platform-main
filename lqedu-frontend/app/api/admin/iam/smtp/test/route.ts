import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";

export const POST = withBff(async (request: Request) => {
  await requireAdminSession();
  const body = await request.json() as { serverId?: string; testEmail?: string };
  return NextResponse.json(await backendAdminJson("/api/admin/iam/smtp/test", {
    method: "POST",
    body: JSON.stringify({ serverId: body.serverId, testEmail: body.testEmail }),
  }));
}, "测试发送失败。");
