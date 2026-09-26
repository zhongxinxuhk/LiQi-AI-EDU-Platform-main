import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";

export async function GET() {
  try {
    await requireAdminSession();
    return NextResponse.json(await backendAdminJson("/api/admin/lab-images"));
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取镜像列表失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}

export async function POST(request: Request) {
  try {
    const session = await requireAdminSession();
    const body = await request.json();
    return NextResponse.json(
      await backendAdminJson("/api/admin/lab-images", {
        method: "POST",
        body: JSON.stringify(body),
        headers: { "X-LQEDU-Actor-User-Id": session.userId },
      })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "创建镜像失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}
