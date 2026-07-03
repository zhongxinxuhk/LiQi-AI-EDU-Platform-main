import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";

export async function GET() {
  try {
    await requireAdminSession();
    return NextResponse.json(await backendAdminJson("/api/admin/iam/users"));
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取用户列表失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}
