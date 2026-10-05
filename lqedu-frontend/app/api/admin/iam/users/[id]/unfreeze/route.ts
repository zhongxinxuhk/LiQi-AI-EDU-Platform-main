import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { adminActorHeaders, requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";

export const POST = withBff(async (
  _request: Request,
  { params }: { params: Promise<{ id: string }> }
) => {
  const session = await requireAdminSession();
  const { id } = await params;
  return NextResponse.json(await backendAdminJson(`/api/admin/iam/users/${id}/unfreeze`, {
    method: "POST",
    headers: adminActorHeaders(session.userId),
    body: JSON.stringify({}),
  }));
}, "解冻用户失败。");
