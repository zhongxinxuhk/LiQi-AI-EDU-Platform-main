import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";

export const GET = withBff(async (request: Request) => {
  const session = await getSession();
  if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
    return NextResponse.json({ message: "需要教师权限。" }, { status: 403 });
  }
  const url = new URL(request.url);
  const params = new URLSearchParams();
  for (const key of ["q", "classId", "limit"]) {
    const value = url.searchParams.get(key);
    if (value) {
      params.set(key, value);
    }
  }
  const query = params.toString();
  return NextResponse.json(await backendAdminJson(`/api/admin/academic/students/search${query ? `?${query}` : ""}`));
}, "搜索学生失败。");
