import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";

type RouteContext = { params: Promise<{ id: string }> };

export async function GET(_request: Request, context: RouteContext) {
  try {
    await requireAdminSession();
    const { id } = await context.params;
    return NextResponse.json(await backendAdminJson(`/api/admin/courses/${id}`));
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取课程详情失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}

export async function PUT(request: Request, context: RouteContext) {
  try {
    await requireAdminSession();
    const { id } = await context.params;
    const body = await request.json();
    return NextResponse.json(
      await backendAdminJson(`/api/admin/courses/${id}`, {
        method: "PUT",
        body: JSON.stringify(body),
      })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "更新课程失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}