import { NextResponse } from "next/server";
import { createSession } from "@/lib/session";
import { auditForwardHeaders } from "@/lib/backend-api";
import { decryptLoginEnvelope } from "@/lib/auth/server-crypto";
import { authenticateIdentity, getDefaultRole } from "@/lib/auth/identity";
import { verifySingleDeviceLogin } from "@/lib/auth/session-guard";
import { getPortalRequiredRole } from "@/lib/portal-config";
import type { SecureLoginEnvelope } from "@/lib/auth/secure-login";
import type { UserRole } from "@/shared/types/auth";

type ConflictStrategy = "reject" | "replace";

const PORTAL_ROLE_LABEL: Record<Extract<UserRole, "student" | "teacher" | "admin">, string> = {
  student: "学生端",
  teacher: "教师工作台",
  admin: "业务运营中后台",
};

export async function POST(request: Request) {
  try {
    const body = (await request.json()) as {
      envelope?: SecureLoginEnvelope;
      conflictStrategy?: ConflictStrategy;
    };

    if (!body.envelope) {
      return NextResponse.json({ message: "登录报文不能为空。" }, { status: 400 });
    }

    const payload = decryptLoginEnvelope(body.envelope);
    if (!payload.username || !payload.password) {
      return NextResponse.json({ message: "账号和密码不能为空。" }, { status: 400 });
    }

    const identity = await authenticateIdentity({
      username: payload.username,
      password: payload.password,
      headers: auditForwardHeaders(request),
    });

    const requiredPortalRole = getPortalRequiredRole();
    let activeRole: UserRole | null;
    let redirectTo: string;

    if (requiredPortalRole) {
      if (!identity.roles.includes(requiredPortalRole)) {
        return NextResponse.json(
          {
            message: `该账号未开通「${PORTAL_ROLE_LABEL[requiredPortalRole]}」权限，请使用对应角色账号登录。`,
          },
          { status: 403 }
        );
      }
      activeRole = requiredPortalRole;
      redirectTo = `/${requiredPortalRole}/dashboard`;
    } else {
      activeRole = identity.roles.length === 1 ? getDefaultRole(identity.roles) : null;
      redirectTo = activeRole ? `/${activeRole}/dashboard` : "/login/roles";
    }

    const singleDevice = verifySingleDeviceLogin({
      username: payload.username,
      role: requiredPortalRole ?? payload.role,
      deviceId: payload.deviceId,
      deviceLabel: payload.deviceLabel,
      replaceExisting: body.conflictStrategy === "replace",
    });

    if (!singleDevice.ok) {
      return NextResponse.json(singleDevice.conflict, { status: 409 });
    }

    await createSession(identity.userId, identity.roles, activeRole);

    return NextResponse.json({
      success: true,
      roles: identity.roles,
      requiresRoleSelection: !activeRole,
      redirectTo,
    });
  } catch (error) {
    const message = error instanceof Error ? error.message : "登录失败，请稍后重试。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
