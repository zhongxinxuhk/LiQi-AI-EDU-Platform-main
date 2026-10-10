import { NextResponse } from "next/server";
import { createSession } from "@/lib/session";
import { auditForwardHeaders, BackendResponseError } from "@/lib/backend-api";
import { decryptLoginEnvelope } from "@/lib/auth/server-crypto";
import { authenticateIdentity, getDefaultRole, toSessionAuthTokens } from "@/lib/auth/identity";
import { verifySingleDeviceLogin } from "@/lib/auth/session-guard";
import { issueTwoFactorTicket, verifyTwoFactorTicket } from "@/lib/auth/two-factor-ticket";
import type { SecureLoginEnvelope } from "@/lib/auth/secure-login";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.auth");

type ConflictStrategy = "reject" | "replace";

export const POST = withBff(async (request: Request) => {
  const body = await request.json() as {
    envelope?: SecureLoginEnvelope;
    conflictStrategy?: ConflictStrategy;
    /** 「替换会话」重试专用：409 冲突响应下发的短时票据（见 lib/auth/two-factor-ticket.ts）。 */
    twoFactorTicket?: unknown;
  };

  if (!body.envelope) {
    return NextResponse.json({ message: t("loginEnvelopeRequired") }, { status: 400 });
  }

  const payload = await decryptLoginEnvelope(body.envelope);
  if (!payload.username || !payload.password) {
    return NextResponse.json({ message: t("credentialsRequired") }, { status: 400 });
  }

  // SM2 信封内的设备标识：写进令牌对绑定与会话 claim（后端按同一值绑定设备，
  // 续期必须回传一致值）。单设备守卫（P1-12）用的是同一个值，语义保持一处。
  const deviceId = typeof payload.deviceId === "string" && payload.deviceId
    ? payload.deviceId
    : undefined;

  const replaceExisting = body.conflictStrategy === "replace";
  const twoFactorTicket = typeof body.twoFactorTicket === "string" ? body.twoFactorTicket : "";

  let identity: Awaited<ReturnType<typeof authenticateIdentity>> | null = null;

  // P1-20 复盘修正：「替换会话」重试若带有效票据（担保两步验证刚刚已在同一设备通过，
  // 见 lib/auth/two-factor-ticket.ts），则本次只验密码（后端 purpose=verify-password），
  // 不重复拦两步验证 —— 否则备用码在第一次尝试已被消费，重试必然失败并计入失败次数。
  // 票据过期 / 篡改 / 换设备 / 换账号时静默回退到标准路径（缺码仍回第二步）。
  if (replaceExisting && twoFactorTicket) {
    const claims = await verifyTwoFactorTicket(twoFactorTicket, { deviceId: payload.deviceId });
    if (claims) {
      const candidate = await authenticateIdentity({
        username: payload.username,
        password: payload.password,
        twoFactorProven: true,
        deviceId,
        headers: auditForwardHeaders(request),
      });
      if (candidate.userId === claims.userId) {
        identity = candidate;
      }
    }
  }

  if (!identity) {
    try {
      identity = await authenticateIdentity({
        username: payload.username,
        password: payload.password,
        totpCode: typeof payload.totpCode === "string" ? payload.totpCode : undefined,
        deviceId,
        headers: auditForwardHeaders(request),
      });
    } catch (error) {
      // 已开启两步验证但本次未带码：这不是登录失败，而是登录流程的第二步。
      // 回 200 + requiresTwoFactor（不建会话、不动单设备占用），客户端补码后重提交。
      if (error instanceof BackendResponseError && error.code === "TWO_FACTOR_REQUIRED") {
        return NextResponse.json({ requiresTwoFactor: true, message: error.message });
      }
      throw error;
    }
  }

  const activeRole = identity.roles.length === 1 ? getDefaultRole(identity.roles) : null;

  const singleDevice = await verifySingleDeviceLogin({
    username: payload.username,
    role: payload.role,
    deviceId: payload.deviceId,
    deviceLabel: payload.deviceLabel,
    replaceExisting,
  });

  if (!singleDevice.ok) {
    // 到这一步密码与两步验证都已通过（或账号本就未开启两步验证）—— 附带短时票据，
    // 让「替换会话」重试不必二次要码（避免备用码被烧掉，见 lib/auth/two-factor-ticket.ts）。
    const ticket = await issueTwoFactorTicket({
      userId: identity.userId,
      deviceId: payload.deviceId,
    });
    return NextResponse.json({ ...singleDevice.conflict, twoFactorTicket: ticket }, { status: 409 });
  }

  // dual / bearer 下把后端令牌对写进会话 claim（legacy 下 identity.authTokens 缺席 → null，
  // 会话与改造前逐字一致）。见 docs/P0-2鉴权模型改造立项报告.md 决策点 D1。
  await createSession(identity.userId, identity.roles, activeRole, toSessionAuthTokens(identity, deviceId));

  return NextResponse.json({
    success: true,
    roles: identity.roles,
    requiresRoleSelection: identity.roles.length > 1,
    redirectTo: "/login/roles",
  });
}, t("loginFailedShort"));
