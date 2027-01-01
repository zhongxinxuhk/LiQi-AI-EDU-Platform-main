import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function POST(
  request: Request,
  context: { params: Promise<{ code: string }> }
) {
  try {
    const session = await getSession();
    if (!session) {
      return NextResponse.json({ message: "未登录。" }, { status: 401 });
    }
    const { code } = await context.params;
    const body = (await request.json().catch(() => ({}))) as { memberNo?: string };
    const qs = body.memberNo ? `?memberNo=${encodeURIComponent(body.memberNo)}` : "";
    return NextResponse.json(
      await backendAdminJson(`/api/iam/invitations/${encodeURIComponent(code)}/accept${qs}`, {
        method: "POST",
        headers: { "X-LQEDU-Actor-User-Id": session.userId },
      })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "接受机构域邀请失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
