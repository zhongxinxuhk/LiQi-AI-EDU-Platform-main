import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { adminActorHeaders, requireAdminSession } from "@/lib/auth/admin-guard";

export async function GET(
  _request: Request,
  { params }: { params: Promise<{ id: string }> }
) {
  try {
    await requireAdminSession();
    const { id } = await params;
    return NextResponse.json(await backendAdminJson(`/api/admin/iam/users/${id}`));
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取用户失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}

export async function PUT(
  request: Request,
  { params }: { params: Promise<{ id: string }> }
) {
  try {
    await requireAdminSession();
    const { id } = await params;
    const body = await request.json();
    return NextResponse.json(await backendAdminJson(`/api/admin/iam/users/${id}`, {
      method: "PUT",
      body: JSON.stringify(body),
    }));
  } catch (error) {
    const message = error instanceof Error ? error.message : "更新用户失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}

export async function DELETE(
  _request: Request,
  { params }: { params: Promise<{ id: string }> }
) {
  try {
    const session = await requireAdminSession();
    const { id } = await params;
    await backendAdminJson(`/api/admin/iam/users/${id}`, {
      method: "DELETE",
      headers: adminActorHeaders(session.userId),
    });
    return new NextResponse(null, { status: 204 });
  } catch (error) {
    const message = error instanceof Error ? error.message : "删除用户失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}
