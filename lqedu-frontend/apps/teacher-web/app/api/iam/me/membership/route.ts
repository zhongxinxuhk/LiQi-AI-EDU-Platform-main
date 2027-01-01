import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function GET() {
  try {
    const session = await getSession();
    if (!session) {
      return NextResponse.json({ message: "未登录。" }, { status: 401 });
    }
    return NextResponse.json(
      await backendAdminJson("/api/iam/me/membership", {
        headers: { "X-LQEDU-Actor-User-Id": session.userId },
      })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取机构域成员身份失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
