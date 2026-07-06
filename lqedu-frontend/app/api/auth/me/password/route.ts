import { NextResponse } from "next/server";
import { backendAdminJson, backendJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import type { AuthenticatedIdentity } from "@/lib/auth/identity";

type PasswordPayload = {
  currentPassword?: unknown;
  newPassword?: unknown;
};

function text(value: unknown) {
  return typeof value === "string" ? value : "";
}

export async function PUT(request: Request) {
  try {
    const session = await getSession();
    if (!session) {
      return NextResponse.json({ message: "未登录。" }, { status: 401 });
    }

    const body = await request.json() as PasswordPayload;
    const currentPassword = text(body.currentPassword);
    const newPassword = text(body.newPassword);
    if (!newPassword) {
      return NextResponse.json({ message: "新密码不能为空。" }, { status: 400 });
    }
    if (newPassword.length < 6) {
      return NextResponse.json({ message: "新密码长度不能少于 6 位。" }, { status: 400 });
    }

    const identity = await backendAdminJson<AuthenticatedIdentity>(`/api/admin/iam/users/${session.userId}`);
    if (identity.passwordConfigured !== false) {
      if (!currentPassword) {
        return NextResponse.json({ message: "当前密码不能为空。" }, { status: 400 });
      }
      await backendJson<AuthenticatedIdentity>("/api/auth/password-login", {
        method: "POST",
        body: JSON.stringify({
          username: identity.username,
          password: currentPassword,
        }),
      });
    }

    await backendAdminJson(`/api/admin/iam/users/${session.userId}/reset-password`, {
      method: "POST",
      headers: {
        "X-LQEDU-Actor-User-Id": session.userId,
      },
      body: JSON.stringify({ password: newPassword }),
    });

    return NextResponse.json({ message: "密码已修改。" });
  } catch (error) {
    const message = error instanceof Error ? error.message : "修改密码失败。";
    return NextResponse.json({ message }, { status: message.includes("未登录") ? 401 : 400 });
  }
}
