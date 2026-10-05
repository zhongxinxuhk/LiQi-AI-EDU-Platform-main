import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { activateSessionRole } from "@/lib/session";
import { isAuthRole } from "@/lib/auth/identity";
import { withBff } from "@/lib/bff";

export const POST = withBff(async (request: Request) => {
  const body = await request.json() as { role?: string };

  if (!body.role || !isAuthRole(body.role)) {
    return NextResponse.json({ message: "请选择有效角色。" }, { status: 400 });
  }

  const session = await activateSessionRole(body.role);

  if (!session) {
    return NextResponse.json({ message: "当前账号无权进入该角色。" }, { status: 403 });
  }

  await backendAdminJson("/api/admin/audit/events", {
    method: "POST",
    body: JSON.stringify({
      eventType: "LOGIN",
      action: "切换登录身份",
      target: body.role,
      success: true,
    }),
  }).catch(() => null);

  return NextResponse.json({
    success: true,
    redirectTo: `/${body.role}/dashboard`,
  });
}, "角色切换失败，请稍后重试。");
