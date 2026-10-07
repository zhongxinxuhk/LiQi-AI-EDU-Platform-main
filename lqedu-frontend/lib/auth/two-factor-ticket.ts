import { createHash } from "node:crypto";
import { SignJWT, jwtVerify } from "jose";
import { requiredSecretEnv } from "@/lib/server-env";

/**
 * 「两步验证已通过」短时票据（P1-20 复盘修正）。
 *
 * <p>背景：单设备登录守卫在两步验证之后执行 —— 已开启两步验证的账号在设备冲突时，
 * 备用码会被第一次尝试消费；用户点「替换会话」重试时同一个码已被消费，重试必然
 * 失败并计入失败次数（TOTP 只是因为 ±1 步窗口允许重放才侥幸能过）。
 *
 * <p>修法：409 冲突响应附带本节签发的短时票据；「替换会话」重试带上它，BFF 验签后
 * 改走后端 `purpose=verify-password`（密码仍会被真实验证，只跳过刚刚已通过的
 * 两步验证步）。票据约束：
 * - 只在「密码 + 两步验证都已通过」后的 409 里下发，单独拿到票据无法登录（仍要密码）；
 * - HS256 签名，密钥由 SESSION_SECRET 做域分隔派生（与会话令牌、SM2 派生密钥互不通用）；
 * - 绑定 userId + deviceId，5 分钟有效；过期 / 篡改 / 换设备 / 换账号一律验签失败；
 * - 只能由服务端签发，客户端仅能原样透传。
 */

// 与 session-token.ts / server-crypto.ts 同一来源、同一强度约束；域分隔在密钥派生里做。
const SESSION_SECRET = process.env.SESSION_SECRET;
const TICKET_KEY_SALT = "lqedu-two-factor-ticket:";
const ISSUER = "lqedu-two-factor-ticket";
const AUDIENCE = "lqedu-login-replace";
/** 票据有效期：覆盖用户看清冲突面板并点「替换会话」的时长。 */
export const TWO_FACTOR_TICKET_TTL_SECONDS = 5 * 60;

let ticketKey: Uint8Array | undefined;

function getTicketKey(): Uint8Array {
  ticketKey ??= new Uint8Array(
    createHash("sha256")
      .update(
        TICKET_KEY_SALT +
          requiredSecretEnv(SESSION_SECRET, "SESSION_SECRET", {
            minLength: 32,
            developmentFallback: "lqedu-dev-secret-key-change-in-production",
          }),
      )
      .digest(),
  );
  return ticketKey;
}

export interface TwoFactorTicketClaims {
  userId: string;
  deviceId: string;
}

/** 签发短时票据；`ttlSeconds` 仅测试用于构造过期票据。 */
export async function issueTwoFactorTicket(
  claims: TwoFactorTicketClaims,
  options?: { ttlSeconds?: number },
): Promise<string> {
  const ttlSeconds = options?.ttlSeconds ?? TWO_FACTOR_TICKET_TTL_SECONDS;
  return new SignJWT({ uid: claims.userId, did: claims.deviceId })
    .setProtectedHeader({ alg: "HS256", typ: "JWT" })
    .setIssuer(ISSUER)
    .setAudience(AUDIENCE)
    .setIssuedAt()
    .setExpirationTime(Math.floor(Date.now() / 1000) + ttlSeconds)
    .sign(getTicketKey());
}

/**
 * 验签并核对设备绑定；任何失败（空票 / 过期 / 篡改 / 换设备 / 跨协议令牌）都返回 null，
 * 由调用方回退到「强制两步验证」的既有路径（fail-closed）。
 */
export async function verifyTwoFactorTicket(
  token: string | undefined,
  expected: { deviceId: string },
): Promise<TwoFactorTicketClaims | null> {
  if (!token) {
    return null;
  }
  try {
    const { payload } = await jwtVerify(token, getTicketKey(), {
      issuer: ISSUER,
      audience: AUDIENCE,
    });
    if (typeof payload.uid !== "string" || typeof payload.did !== "string") {
      return null;
    }
    if (payload.did !== expected.deviceId) {
      return null;
    }
    return { userId: payload.uid, deviceId: payload.did };
  } catch {
    return null;
  }
}