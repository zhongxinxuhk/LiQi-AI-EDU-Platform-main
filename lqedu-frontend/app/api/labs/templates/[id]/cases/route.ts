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
    const data = await backendAdminJson(`/api/labs/templates/${encodeURIComponent(id)}/cases`);
    return NextResponse.json(data);
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取评测用例失败。";
    return NextResponse.json({ message }, { status: 502 });
  }
}

export async function POST(
  request: Request,
  { params }: { params: Promise<{ id: string }> }
) {
  try {
    const session = await getSession();
    if (!session || (session.role !== "admin" && session.role !== "teacher")) {
      return NextResponse.json({ message: "仅教师或管理员可新增评测用例。" }, { status: 403 });
    }
    const { id } = await params;
    const body = await request.json();
    const data = await backendAdminJson(`/api/labs/templates/${encodeURIComponent(id)}/cases`, {
      method: "POST",
      body: JSON.stringify(body),
    });
    return NextResponse.json(data, { status: 201 });
  } catch (error) {
    const message = error instanceof Error ? error.message : "新增评测用例失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
