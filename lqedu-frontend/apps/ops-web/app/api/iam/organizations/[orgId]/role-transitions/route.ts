import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function GET(
  request: Request,
  context: { params: Promise<{ orgId: string }> }
) {
  try {
    const session = await getSession();
    if (!session || session.role !== "admin") {
      return NextResponse.json({ message: "需要机构管理员权限。" }, { status: 403 });
    }
    const { orgId } = await context.params;
    const url = new URL(request.url);
    const status = url.searchParams.get("status");
    const qs = status ? `?status=${encodeURIComponent(status)}` : "";
    return NextResponse.json(
      await backendAdminJson(`/api/iam/organizations/${encodeURIComponent(orgId)}/role-transitions${qs}`, {
        headers: { "X-LQEDU-Actor-User-Id": session.userId },
      })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取角色变更审批单失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
