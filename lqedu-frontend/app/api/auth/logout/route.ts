import { NextResponse } from "next/server";
import { cookies } from "next/headers";
import { backendAdminJson } from "@/lib/backend-api";
import { deleteSession, getSession } from "@/lib/session";

export async function POST() {
  const session = await getSession();
  if (session) {
    await backendAdminJson("/api/admin/audit/events", {
      method: "POST",
      body: JSON.stringify({
        eventType: "LOGIN",
        action: "退出登录",
        target: session.role ?? "未选择身份",
        success: true,
      }),
    }).catch(() => null);
  }

  await deleteSession();

  const cookieStore = await cookies();
  cookieStore.delete("feishu_oauth_state");
  cookieStore.delete("feishu_oauth_app");
  cookieStore.delete("today_campus_oauth_state");

  return NextResponse.json({ success: true, redirectTo: "/login" });
}
