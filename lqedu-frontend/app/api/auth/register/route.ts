import { NextResponse } from "next/server";
import { createSession } from "@/lib/session";
import { auditForwardHeaders, backendJson } from "@/lib/backend-api";
import { getDefaultRole, type AuthenticatedIdentity } from "@/lib/auth/identity";

export async function POST(request: Request) {
  try {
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

    const identity = await backendJson<AuthenticatedIdentity>("/api/auth/register", {
      method: "POST",
      headers: auditForwardHeaders(request),
      body: JSON.stringify(body),
    });
    const requestedRole = body.role && identity.roles.includes(body.role) ? body.role : null;
    const activeRole = requestedRole ?? (identity.roles.length === 1 ? getDefaultRole(identity.roles) : null);
    await createSession(identity.userId, identity.roles, activeRole);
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
  } catch (error) {
    const message = error instanceof Error ? error.message : "注册失败，请稍后重试。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
