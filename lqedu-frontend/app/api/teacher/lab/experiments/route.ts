import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";

async function requireTeacherSession() {
  const session = await getSession();
  if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
    return null;
  }
  return session;
}

export const GET = withBff(async (request: Request) => {
  const session = await requireTeacherSession();
  if (!session) {
    return NextResponse.json({ message: "需要教师权限。" }, { status: 403 });
  }
  const url = new URL(request.url);
  const params = new URLSearchParams();
  for (const key of ["courseId", "status", "page", "pageSize"]) {
    const value = url.searchParams.get(key);
    if (value) params.set(key, value);
  }
  const query = params.toString();
  return NextResponse.json(
    await backendAdminJson(
      `/api/admin/teachers/${session.userId}/experiment-templates${query ? `?${query}` : ""}`
    )
  );
}, "获取实验模板列表失败。");

export const POST = withBff(async (request: Request) => {
  const session = await requireTeacherSession();
  if (!session) {
    return NextResponse.json({ message: "需要教师权限。" }, { status: 403 });
  }
  const body = await request.json();
  return NextResponse.json(
    await backendAdminJson(`/api/admin/teachers/${session.userId}/experiment-templates`, {
      method: "POST",
      body: JSON.stringify(body),
    })
  );
}, "创建实验模板失败。");