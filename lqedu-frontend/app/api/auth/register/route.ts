import { NextResponse } from "next/server";
import { createSession } from "@/lib/session";
import { auditForwardHeaders, backendJson } from "@/lib/backend-api";
import { expectAuthenticatedIdentity, getDefaultRole, toSessionAuthTokens } from "@/lib/auth/identity";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.auth");

export const POST = withBff(async (request: Request) => {
  const body = await request.json() as {
    username?: string;
    password?: string;
    role?: "student" | "teacher";
    displayNameZh?: string;
    displayNameEn?: string;
    mobile?: string;
    email?: string;
    emailCode?: string;
    schoolName?: string | null;
    collegeName?: string | null;
    majorName?: string | null;
  };

  const identity = expectAuthenticatedIdentity(await backendJson<unknown>("/api/auth/register", {
    method: "POST",
    headers: auditForwardHeaders(request),
    body: JSON.stringify(body),
  }), "/api/auth/register");
  const requestedRole = body.role && identity.roles.includes(body.role) ? body.role : null;
  const activeRole = requestedRole ?? (identity.roles.length === 1 ? getDefaultRole(identity.roles) : null);
  // dual / bearer 下后端会随注册应答签发令牌对（deviceId 未绑定：注册请求无设备标识，
  // 续期时不校验设备）；legacy 下缺席 → null，会话与改造前一致。
  await createSession(identity.userId, identity.roles, activeRole, toSessionAuthTokens(identity));
  const redirectTo = activeRole === "teacher"
    ? "/teacher/settings"
    : activeRole === "student"
      ? "/student/settings"
      : "/login/roles";

  return NextResponse.json({
    success: true,
    roles: identity.roles,
    requiresRoleSelection: activeRole == null,
    redirectTo,
  });
}, t("registerFailed"));
