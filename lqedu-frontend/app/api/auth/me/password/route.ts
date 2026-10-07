import { NextResponse } from "next/server";
import { backendAdminJson, backendJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import type { AuthenticatedIdentity } from "@/lib/auth/identity";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.auth");
const tc = getTranslations("Api.common");

type PasswordPayload = {
  currentPassword?: unknown;
  newPassword?: unknown;
};

function text(value: unknown) {
  return typeof value === "string" ? value : "";
}

export const PUT = withBff(async (request: Request) => {
  const session = await getSession();
  if (!session) {
    return NextResponse.json({ message: tc("unauthorized") }, { status: 401 });
  }

  const body = await request.json() as PasswordPayload;
  const currentPassword = text(body.currentPassword);
  const newPassword = text(body.newPassword);
  if (!newPassword) {
    return NextResponse.json({ message: t("newPasswordRequired") }, { status: 400 });
  }
  if (newPassword.length < 6) {
    return NextResponse.json({ message: t("newPasswordTooShort") }, { status: 400 });
  }

  const identity = await backendAdminJson<AuthenticatedIdentity>(`/api/admin/iam/users/${session.userId}`);
  if (identity.passwordConfigured !== false) {
    if (!currentPassword) {
      return NextResponse.json({ message: t("currentPasswordRequired") }, { status: 400 });
    }
    // purpose=verify-password：这是会话内的当前密码步进校验，不是登录，
    // 不触发两步验证拦截（否则已开两步验证的学生将无法走改密流程）。
    await backendJson<AuthenticatedIdentity>("/api/auth/password-login", {
      method: "POST",
      body: JSON.stringify({
        username: identity.username,
        password: currentPassword,
        purpose: "verify-password",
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

  return NextResponse.json({ message: t("passwordChanged") });
}, t("passwordChangeFailed"));
