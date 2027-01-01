import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function POST(
  request: Request,
  context: { params: Promise<{ requestId: string }> }
) {
  try {
    const session = await getSession();
    if (!session || session.role !== "admin") {
      return NextResponse.json({ message: "需要机构管理员权限。" }, { status: 403 });
    }
    const { requestId } = await context.params;
    const body = await request.json().catch(() => ({}));
    return NextResponse.json(
      await backendAdminJson(`/api/iam/role-transitions/${encodeURIComponent(requestId)}/approve`, {
        method: "POST",
        headers: { "X-LQEDU-Actor-User-Id": session.userId },
        body: JSON.stringify(body),
      })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "审批通过失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
