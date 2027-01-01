import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function GET(
  _request: Request,
  { params }: { params: Promise<{ id: string }> }
) {
  try {
    const session = await getSession();
    if (!session) {
      return NextResponse.json({ message: "未登录。" }, { status: 401 });
    }
    const { id } = await params;
    const data = await backendAdminJson(`/api/labs/templates/${encodeURIComponent(id)}`);
    return NextResponse.json(data);
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取实验模板详情失败。";
    return NextResponse.json({ message }, { status: 502 });
  }
}

export async function PUT(
  request: Request,
  { params }: { params: Promise<{ id: string }> }
) {
  try {
    const session = await getSession();
    if (!session || (session.role !== "admin" && session.role !== "teacher")) {
      return NextResponse.json({ message: "仅教师或管理员可修改实验模板。" }, { status: 403 });
    }
    const { id } = await params;
    const body = await request.json();
    const data = await backendAdminJson(`/api/labs/templates/${encodeURIComponent(id)}`, {
      method: "PUT",
      body: JSON.stringify(body),
    });
    return NextResponse.json(data);
  } catch (error) {
    const message = error instanceof Error ? error.message : "更新实验模板失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}

export async function DELETE(
  _request: Request,
  { params }: { params: Promise<{ id: string }> }
) {
  try {
    const session = await getSession();
    if (!session || (session.role !== "admin" && session.role !== "teacher")) {
      return NextResponse.json({ message: "仅教师或管理员可删除实验模板。" }, { status: 403 });
    }
    const { id } = await params;
    await backendAdminJson(`/api/labs/templates/${encodeURIComponent(id)}`, {
      method: "DELETE",
    });
    return new NextResponse(null, { status: 204 });
  } catch (error) {
    const message = error instanceof Error ? error.message : "删除实验模板失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
