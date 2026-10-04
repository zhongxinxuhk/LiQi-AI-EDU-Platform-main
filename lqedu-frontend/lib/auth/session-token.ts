import { SignJWT, jwtVerify } from "jose";
import type { JWTPayload } from "jose";
import { requiredSecretEnv } from "@/lib/server-env";
import type { SessionPayload, UserRole } from "@/shared/types/auth";

const SESSION_SECRET = process.env.SESSION_SECRET;
let encodedKey: Uint8Array | undefined;

export const SESSION_COOKIE_NAME = "session";
export const SESSION_EXPIRY_MS = 7 * 24 * 60 * 60 * 1000;

type RawSessionPayload = JWTPayload & {
  userId?: unknown;
  role?: unknown;
  roles?: unknown;
  expiresAt?: unknown;
};

function isUserRole(role: unknown): role is UserRole {
  return typeof role === "string"
    && ["student", "teacher", "admin", "researcher", "mentor", "auditor"].includes(role);
}

function normalizeExpiresAt(value: unknown): Date | null {
  if (value instanceof Date) {
    return Number.isNaN(value.getTime()) ? null : value;
  }

  if (typeof value === "string" || typeof value === "number") {
    const expiresAt = new Date(value);
    return Number.isNaN(expiresAt.getTime()) ? null : expiresAt;
  }

  return null;
}

function normalizePayload(payload: RawSessionPayload): SessionPayload | null {
  if (typeof payload.userId !== "string") {
    return null;
  }

  const roles = Array.isArray(payload.roles) ? payload.roles.filter(isUserRole) : [];
  if (roles.length === 0) {
    return null;
  }

  const role = payload.role === null || payload.role === undefined
    ? null
    : isUserRole(payload.role)
      ? payload.role
      : null;
  const expiresAt = normalizeExpiresAt(payload.expiresAt);

  if (!expiresAt || expiresAt.getTime() <= Date.now()) {
    return null;
  }

  return {
    userId: payload.userId,
    role,
    roles,
    expiresAt,
  };
}

function getEncodedKey() {
  encodedKey ??= new TextEncoder().encode(
    requiredSecretEnv(SESSION_SECRET, "SESSION_SECRET", {
      minLength: 32,
      developmentFallback: "lqedu-dev-secret-key-change-in-production",
    }),
  );
  return encodedKey;
}

/**
 * 校验会话密钥配置，供服务启动时调用（见 `instrumentation.ts`）。
 *
 * <p>{@link getEncodedKey} 在密钥缺失、过短或形如占位符时会抛错。这类问题是
 * <b>配置错误</b>，必须在启动期以异常形式暴露，而不是等到第一个请求时再表现为
 * 某种业务现象。
 */
export function assertSessionSecretConfigured(): void {
  getEncodedKey();
}

export async function signSessionToken(payload: SessionPayload): Promise<string> {
  return new SignJWT({
    userId: payload.userId,
    role: payload.role,
    roles: payload.roles,
    expiresAt: payload.expiresAt.toISOString(),
  })
    .setProtectedHeader({ alg: "HS256" })
    .setIssuedAt()
    .setExpirationTime("7d")
    .sign(getEncodedKey());
}

export async function verifySessionToken(session: string | undefined = ""): Promise<SessionPayload | null> {
  if (!session) {
    return null;
  }

  // ⚠️ 取密钥必须放在 try 之外。
  // getEncodedKey() 在密钥缺失 / 过短 / 形如占位符时会抛错，那是「配置错误」而非
  // 「令牌无效」。一旦放进 try，就会被下面的裸 catch 吞掉，把配置错误伪装成
  // 「所有人都是未登录」——而 signSessionToken 因为没包 try 会直接 500，
  // 于是同一个配置错在登录与校验两侧表现不一致，极难定位。
  const key = getEncodedKey();

  try {
    const { payload } = await jwtVerify(session, key, {
      algorithms: ["HS256"],
    });
    return normalizePayload(payload as RawSessionPayload);
  } catch {
    // 走到这里的一定是「令牌本身不可用」：签名不符、已过期、结构非法。
    return null;
  }
}
