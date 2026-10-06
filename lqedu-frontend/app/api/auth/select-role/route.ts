import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { activateSessionRole } from "@/lib/session";
import { isAuthRole } from "@/lib/auth/identity";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.auth");

export const POST = withBff(async (request: Request) => {
  const body = await request.json() as { role?: string };

  if (!body.role || !isAuthRole(body.role)) {
    return NextResponse.json({ message: t("invalidRole") }, { status: 400 });
  }

  const session = await activateSessionRole(body.role);

  if (!session) {
    return NextResponse.json({ message: t("roleForbidden") }, { status: 403 });
  }

  await backendAdminJson("/api/admin/audit/events", {
    method: "POST",
    body: JSON.stringify({
      eventType: "LOGIN",
      action: t("auditActionSwitchRole"),
      target: body.role,
      success: true,
    }),
  }).catch(() => null);

  return NextResponse.json({
    success: true,
    redirectTo: `/${body.role}/dashboard`,
  });
}, t("roleChangeFailed"));
