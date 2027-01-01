import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";

const DEFAULT_ORG_ID = "00000000-0000-0000-0000-000000000001";

export async function GET(request: Request) {
  try {
    await requireAdminSession();
    const url = new URL(request.url);
    const orgId = url.searchParams.get("organizationId")?.trim() || DEFAULT_ORG_ID;
    return NextResponse.json(
      await backendAdminJson(`/api/scheduler/quotas/${encodeURIComponent(orgId)}`),
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取机构算力配额失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}

export async function PUT(request: Request) {
  try {
    await requireAdminSession();
    const body = (await request.json().catch(() => ({}))) as {
      organizationId?: string;
      maxConcurrentJobs?: number;
      maxGpuCount?: number;
      maxCpuCores?: number;
    };
    const orgId = body.organizationId?.trim() || DEFAULT_ORG_ID;
    return NextResponse.json(
      await backendAdminJson(`/api/scheduler/quotas/${encodeURIComponent(orgId)}`, {
        method: "PUT",
        body: JSON.stringify({
          maxConcurrentJobs: body.maxConcurrentJobs,
          maxGpuCount: body.maxGpuCount,
          maxCpuCores: body.maxCpuCores,
        }),
      }),
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "更新机构算力配额失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}
