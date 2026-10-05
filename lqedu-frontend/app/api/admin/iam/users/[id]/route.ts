import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { adminActorHeaders, requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";

export const GET = withBff(async (
  _request: Request,
  { params }: { params: Promise<{ id: string }> }
) => {
  await requireAdminSession();
  const { id } = await params;
  return NextResponse.json(await backendAdminJson(`/api/admin/iam/users/${id}`));
}, "获取用户失败。");

export const PUT = withBff(async (
  request: Request,
  { params }: { params: Promise<{ id: string }> }
) => {
  await requireAdminSession();
  const { id } = await params;
  const body = await request.json();
  return NextResponse.json(await backendAdminJson(`/api/admin/iam/users/${id}`, {
    method: "PUT",
    body: JSON.stringify(body),
  }));
}, "更新用户失败。");

export const DELETE = withBff(async (
  _request: Request,
  { params }: { params: Promise<{ id: string }> }
) => {
  const session = await requireAdminSession();
  const { id } = await params;
  await backendAdminJson(`/api/admin/iam/users/${id}`, {
    method: "DELETE",
    headers: adminActorHeaders(session.userId),
  });
  return new NextResponse(null, { status: 204 });
}, "删除用户失败。");
