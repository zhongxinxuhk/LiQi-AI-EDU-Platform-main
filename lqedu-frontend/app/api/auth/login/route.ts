import { NextResponse } from "next/server";
import { createSession } from "@/lib/session";
import { auditForwardHeaders } from "@/lib/backend-api";
import { decryptLoginEnvelope } from "@/lib/auth/server-crypto";
import { authenticateIdentity, getDefaultRole } from "@/lib/auth/identity";
import { verifySingleDeviceLogin } from "@/lib/auth/session-guard";
import type { SecureLoginEnvelope } from "@/lib/auth/secure-login";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.auth");

type ConflictStrategy = "reject" | "replace";

export const POST = withBff(async (request: Request) => {
  const body = await request.json() as {
    envelope?: SecureLoginEnvelope;
    conflictStrategy?: ConflictStrategy;
  };

  if (!body.envelope) {
    return NextResponse.json({ message: t("loginEnvelopeRequired") }, { status: 400 });
  }

  const payload = await decryptLoginEnvelope(body.envelope);
  if (!payload.username || !payload.password) {
    return NextResponse.json({ message: t("credentialsRequired") }, { status: 400 });
  }

  const identity = await authenticateIdentity({
    username: payload.username,
    password: payload.password,
    headers: auditForwardHeaders(request),
  });
  const activeRole = identity.roles.length === 1 ? getDefaultRole(identity.roles) : null;

  const singleDevice = await verifySingleDeviceLogin({
    username: payload.username,
    role: payload.role,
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
    requiresRoleSelection: identity.roles.length > 1,
    redirectTo: "/login/roles",
  });
}, t("loginFailedShort"));
