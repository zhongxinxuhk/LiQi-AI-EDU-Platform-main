import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function GET(request: Request) {
  try {
    const session = await getSession();
    if (!session || (session.role !== "admin" && session.role !== "teacher")) {
      return NextResponse.json({ message: "需要教师或管理员权限。" }, { status: 403 });
    }
    const url = new URL(request.url);
    const params = new URLSearchParams();
    for (const key of ["q", "semester", "status", "teacherId", "page", "pageSize"]) {
      const value = url.searchParams.get(key);
      if (value) params.set(key, value);
    }
    const qs = params.toString();
    return NextResponse.json(await backendAdminJson(`/api/admin/academic/courses${qs ? `?${qs}` : ""}`));
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取课程列表失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}

export async function POST(request: Request) {
  try {
    const session = await getSession();
    if (!session || (session.role !== "admin" && session.role !== "teacher")) {
      return NextResponse.json({ message: "需要教师或管理员权限。" }, { status: 403 });
    }
    const body = await request.json();
    return NextResponse.json(
      await backendAdminJson("/api/admin/academic/courses", {
        method: "POST",
        body: JSON.stringify(body),
      })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "创建课程失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
