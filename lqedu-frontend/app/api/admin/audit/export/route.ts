import { NextResponse } from "next/server";
import { backendAdminFetch } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";

export async function GET(request: Request) {
  try {
    await requireAdminSession();
    const url = new URL(request.url);
    const params = new URLSearchParams();
    for (const key of ["type", "actorUserId", "organizationId", "q", "limit"]) {
      const value = url.searchParams.get(key);
      if (value) params.set(key, value);
    }
    const query = params.toString();
    const upstream = await backendAdminFetch(`/api/admin/audit/logs/export${query ? `?${query}` : ""}`);
    if (!upstream.ok) {
      return NextResponse.json(
        { message: `导出审计日志失败（HTTP ${upstream.status}）。` },
        { status: upstream.status },
      );
    }
    const bytes = await upstream.arrayBuffer();
    return new NextResponse(bytes, {
      status: 200,
      headers: {
        "Content-Type": "text/csv; charset=utf-8",
        "Content-Disposition": 'attachment; filename="lqedu-audit-logs.csv"',
      },
    });
  } catch (error) {
    const message = error instanceof Error ? error.message : "导出审计日志失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}
