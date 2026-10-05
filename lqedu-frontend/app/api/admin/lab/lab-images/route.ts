import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";

export const GET = withBff(async () => {
  await requireAdminSession();
  return NextResponse.json(await backendAdminJson("/api/admin/lab-images"));
}, "获取镜像列表失败。");

export const POST = withBff(async (request: Request) => {
  const session = await requireAdminSession();
  const body = await request.json();
  return NextResponse.json(
    await backendAdminJson("/api/admin/lab-images", {
      method: "POST",
      body: JSON.stringify(body),
      headers: { "X-LQEDU-Actor-User-Id": session.userId },
    })
  );
}, "创建镜像失败。");
