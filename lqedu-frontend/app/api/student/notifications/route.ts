import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function GET(request: Request) {
  try {
    const session = await getSession();
    if (!session || session.role !== "student" || !session.roles.includes("student")) {
      return NextResponse.json({ message: "需要学生权限。" }, { status: 403 });
    }
    const url = new URL(request.url);
    const params = new URLSearchParams();
    for (const key of ["page", "pageSize"]) {
      const value = url.searchParams.get(key);
      if (value) params.set(key, value);
    }
    const query = params.toString();
    return NextResponse.json(
      await backendAdminJson(`/api/admin/students/${session.userId}/notifications${query ? `?${query}` : ""}`)
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取通知列表失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}