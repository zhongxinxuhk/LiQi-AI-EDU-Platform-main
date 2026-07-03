import { NextResponse } from "next/server";
import { activateSessionRole } from "@/lib/session";
import { isAuthRole } from "@/lib/auth/identity";

export async function POST(request: Request) {
  try {
    const body = await request.json() as { role?: string };

    if (!body.role || !isAuthRole(body.role)) {
      return NextResponse.json({ message: "请选择有效角色。" }, { status: 400 });
    }

    const session = await activateSessionRole(body.role);

    if (!session) {
      return NextResponse.json({ message: "当前账号无权进入该角色。" }, { status: 403 });
    }

    return NextResponse.json({
      success: true,
      redirectTo: `/${body.role}/dashboard`,
    });
  } catch (error) {
    const message = error instanceof Error ? error.message : "角色切换失败，请稍后重试。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
