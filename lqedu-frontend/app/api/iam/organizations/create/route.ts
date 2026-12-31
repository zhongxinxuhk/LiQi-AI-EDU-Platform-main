import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function POST(request: Request) {
  try {
    const session = await getSession();
    if (!session) {
      return NextResponse.json({ message: "未登录。" }, { status: 401 });
    }
    const body = await request.json();
    return NextResponse.json(
      await backendAdminJson("/api/iam/organizations/create", {
        method: "POST",
        headers: { "X-LQEDU-Actor-User-Id": session.userId },
        body: JSON.stringify(body),
      })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "创建机构域失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
