import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { adminActorHeaders, requireAdminSession } from "@/lib/auth/admin-guard";

export async function GET(request: Request) {
  try {
    await requireAdminSession();
    const url = new URL(request.url);
    const params = new URLSearchParams();
    for (const key of ["q", "qType", "role", "status", "unit", "collegeName", "majorName", "page", "pageSize"]) {
      const value = url.searchParams.get(key);
      if (value) {
        params.set(key, value);
      }
    }
    const query = params.toString();
    return NextResponse.json(await backendAdminJson(`/api/admin/iam/users${query ? `?${query}` : ""}`));
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取用户列表失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}

export async function DELETE(request: Request) {
  try {
    const session = await requireAdminSession();
    const body = await request.json();
    await backendAdminJson("/api/admin/iam/users", {
      method: "DELETE",
      headers: adminActorHeaders(session.userId),
      body: JSON.stringify(body),
    });
    return new NextResponse(null, { status: 204 });
  } catch (error) {
    const message = error instanceof Error ? error.message : "删除用户失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}

export async function POST(request: Request) {
  try {
    await requireAdminSession();
    const body = await request.json();
    return NextResponse.json(await backendAdminJson("/api/admin/iam/users", {
      method: "POST",
      body: JSON.stringify(body),
    }));
  } catch (error) {
    const message = error instanceof Error ? error.message : "创建用户失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}
