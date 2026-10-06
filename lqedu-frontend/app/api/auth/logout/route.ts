import { NextResponse } from "next/server";
import { cookies } from "next/headers";
import { backendAdminJson } from "@/lib/backend-api";
import { withBff } from "@/lib/bff";
import { deleteSession, getSession } from "@/lib/session";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.auth");

export const POST = withBff(async () => {
  const session = await getSession();
  if (session) {
    // 审计写入失败不应阻断登出 —— 这里显式降级。
    await backendAdminJson("/api/admin/audit/events", {
      method: "POST",
      body: JSON.stringify({
        eventType: "LOGIN",
        action: t("auditActionLogout"),
        target: session.role ?? t("auditNoActiveRole"),
        success: true,
      }),
    }).catch(() => null);
  }

  await deleteSession();

  const cookieStore = await cookies();
  cookieStore.delete("feishu_oauth_state");
  cookieStore.delete("today_campus_oauth_state");

  return NextResponse.json({ success: true, redirectTo: "/login" });
}, t("logoutFailed"));
