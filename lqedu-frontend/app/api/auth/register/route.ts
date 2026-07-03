import { NextResponse } from "next/server";
import { createSession } from "@/lib/session";
import { backendJson } from "@/lib/backend-api";
import { getDefaultRole, type AuthenticatedIdentity } from "@/lib/auth/identity";

export async function POST(request: Request) {
  try {
    const body = await request.json() as {
      username?: string;
      password?: string;
      displayNameZh?: string;
      displayNameEn?: string;
      mobile?: string;
      email?: string;
    };

    const identity = await backendJson<AuthenticatedIdentity>("/api/auth/register", {
      method: "POST",
      body: JSON.stringify(body),
    });
    const activeRole = identity.roles.length === 1 ? getDefaultRole(identity.roles) : null;
    await createSession(identity.userId, identity.roles, activeRole);

    return NextResponse.json({
      success: true,
      roles: identity.roles,
      requiresRoleSelection: identity.roles.length > 1,
      redirectTo: activeRole ? `/${activeRole}/dashboard` : "/login/roles",
    });
  } catch (error) {
    const message = error instanceof Error ? error.message : "注册失败，请稍后重试。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
