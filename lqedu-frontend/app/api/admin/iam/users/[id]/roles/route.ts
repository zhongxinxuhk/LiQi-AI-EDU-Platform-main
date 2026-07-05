import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";

export async function PUT(
  request: Request,
  { params }: { params: Promise<{ id: string }> }
) {
  try {
    await requireAdminSession();
    const { id } = await params;
    const body = await request.json();
    return NextResponse.json(await backendAdminJson(`/api/admin/iam/users/${id}/roles`, {
      method: "PUT",
      body: JSON.stringify(body),
    }));
  } catch (error) {
    const message = error instanceof Error ? error.message : "更新用户角色失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}
