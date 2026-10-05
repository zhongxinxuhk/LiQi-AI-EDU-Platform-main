import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";

export const GET = withBff(async (request: Request) => {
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
}, "获取通知列表失败。");