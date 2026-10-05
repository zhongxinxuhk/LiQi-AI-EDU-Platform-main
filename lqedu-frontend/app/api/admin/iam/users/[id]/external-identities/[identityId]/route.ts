import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";

export const DELETE = withBff(async (
  _request: Request,
  { params }: { params: Promise<{ id: string; identityId: string }> }
) => {
  await requireAdminSession();
  const { id, identityId } = await params;
  return NextResponse.json(await backendAdminJson(`/api/admin/iam/users/${id}/external-identities/${identityId}`, {
    method: "DELETE",
  }));
}, "解绑外部账号失败。");
