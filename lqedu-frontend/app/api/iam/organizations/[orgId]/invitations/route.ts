import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function POST(
  request: Request,
  context: { params: Promise<{ orgId: string }> }
) {
  try {
    const session = await getSession();
    if (!session || (session.role !== "admin" && session.role !== "teacher")) {
      return NextResponse.json({ message: "无权签发机构邀请码。" }, { status: 403 });
    }
    const { orgId } = await context.params;
    const body = await request.json();
    return NextResponse.json(
      await backendAdminJson(`/api/iam/organizations/${encodeURIComponent(orgId)}/invitations`, {
        method: "POST",
        headers: { "X-LQEDU-Actor-User-Id": session.userId },
        body: JSON.stringify(body),
      })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "签发机构邀请码失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
