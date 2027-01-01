import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function GET(request: Request) {
  try {
    const session = await getSession();
    if (!session) {
      return NextResponse.json({ message: "未登录。" }, { status: 401 });
    }
    const url = new URL(request.url);
    const enabledOnly = url.searchParams.get("enabledOnly");
    const query = enabledOnly ? `?enabledOnly=${encodeURIComponent(enabledOnly)}` : "";
    const data = await backendAdminJson(`/api/labs/templates${query}`);
    return NextResponse.json(data);
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取实验模板失败。";
    return NextResponse.json({ message }, { status: 502 });
  }
}

export async function POST(request: Request) {
  try {
    const session = await getSession();
    if (!session || (session.role !== "admin" && session.role !== "teacher")) {
      return NextResponse.json({ message: "仅教师或管理员可创建实验模板。" }, { status: 403 });
    }
    const body = await request.json();
    const data = await backendAdminJson("/api/labs/templates", {
      method: "POST",
      body: JSON.stringify(body),
    });
    return NextResponse.json(data, { status: 201 });
  } catch (error) {
    const message = error instanceof Error ? error.message : "创建实验模板失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
