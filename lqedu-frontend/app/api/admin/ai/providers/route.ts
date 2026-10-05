import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";

export const GET = withBff(async () => {
  await requireAdminSession();
  return NextResponse.json(await backendAdminJson("/api/admin/ai-model-providers"));
}, "获取模型提供商失败。");

export const POST = withBff(async (request: Request) => {
  await requireAdminSession();
  const body = await request.json();
  return NextResponse.json(
    await backendAdminJson("/api/admin/ai-model-providers", {
      method: "POST",
      body: JSON.stringify(body),
    })
  );
}, "创建模型提供商失败。");
