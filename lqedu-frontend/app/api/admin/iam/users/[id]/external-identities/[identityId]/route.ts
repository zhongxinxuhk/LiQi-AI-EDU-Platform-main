import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";

export async function DELETE(
  _request: Request,
  { params }: { params: Promise<{ id: string; identityId: string }> }
) {
  try {
    await requireAdminSession();
    const { id, identityId } = await params;
    return NextResponse.json(await backendAdminJson(`/api/admin/iam/users/${id}/external-identities/${identityId}`, {
      method: "DELETE",
    }));
  } catch (error) {
    const message = error instanceof Error ? error.message : "解绑外部账号失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}
