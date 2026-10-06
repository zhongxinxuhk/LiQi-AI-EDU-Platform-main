import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { adminActorHeaders, requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.admin");

export const GET = withBff(async (
  _request: Request,
  { params }: { params: Promise<{ id: string }> }
) => {
  await requireAdminSession();
  const { id } = await params;
  return NextResponse.json(await backendAdminJson(`/api/admin/iam/users/${id}`));
}, t("userLoadFailed"));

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
}, t("userUpdateFailed"));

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
}, t("userDeleteFailed"));
