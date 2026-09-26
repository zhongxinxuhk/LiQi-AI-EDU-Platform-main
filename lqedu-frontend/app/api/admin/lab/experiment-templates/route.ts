import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";

export async function GET(request: Request) {
  try {
    await requireAdminSession();
    const url = new URL(request.url);
    const params = new URLSearchParams();
    for (const key of ["courseId", "status", "page", "pageSize"]) {
      const value = url.searchParams.get(key);
      if (value) params.set(key, value);
    }
    const query = params.toString();
    return NextResponse.json(
      await backendAdminJson(`/api/admin/experiment-templates${query ? `?${query}` : ""}`)
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取实验模板失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}

export async function POST(request: Request) {
  try {
    const session = await requireAdminSession();
    const body = await request.json();
    return NextResponse.json(
      await backendAdminJson("/api/admin/experiment-templates", {
        method: "POST",
        body: JSON.stringify(body),
        headers: { "X-LQEDU-Actor-User-Id": session.userId },
      })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "创建实验模板失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}
