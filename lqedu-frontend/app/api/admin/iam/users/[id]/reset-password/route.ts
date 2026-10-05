import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { adminActorHeaders, requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";

export const POST = withBff(async (
  request: Request,
  { params }: { params: Promise<{ id: string }> }
) => {
  const session = await requireAdminSession();
  const { id } = await params;
  const body = await request.json();
  return NextResponse.json(await backendAdminJson(`/api/admin/iam/users/${id}/reset-password`, {
    method: "POST",
    headers: adminActorHeaders(session.userId),
    body: JSON.stringify(body),
  }));
}, "重置用户密码失败。");
