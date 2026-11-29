import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { adminActorHeaders, requireAdminSession } from "@/lib/auth/admin-guard";

export async function POST(
  _request: Request,
  { params }: { params: Promise<{ id: string }> }
) {
  try {
    const session = await requireAdminSession();
    const { id } = await params;
    return NextResponse.json(await backendAdminJson(`/api/admin/iam/users/${id}/unfreeze`, {
      method: "POST",
      headers: adminActorHeaders(session.userId),
      body: JSON.stringify({}),
    }));
  } catch (error) {
    const message = error instanceof Error ? error.message : "解冻用户失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}
