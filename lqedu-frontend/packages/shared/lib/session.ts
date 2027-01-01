import "server-only";
import { cookies } from "next/headers";
import {
  SESSION_COOKIE_NAME,
  SESSION_EXPIRY_MS,
  signSessionToken,
  verifySessionToken,
} from "@/lib/auth/session-token";
import type { SessionPayload, UserRole } from "@/shared/types/auth";

/**
 * 加密会话载荷为 JWT
 */
export async function encrypt(payload: SessionPayload): Promise<string> {
  return signSessionToken(payload);
}

/**
 * 解密 JWT 并返回会话载荷
 */
export async function decrypt(session: string | undefined = ""): Promise<SessionPayload | null> {
  return verifySessionToken(session);
}

function isCookieSecure(): boolean {
  if (process.env.LQEDU_COOKIE_SECURE === "true") return true;
  if (process.env.LQEDU_COOKIE_SECURE === "false") return false;
  return false;
}

/**
 * 创建会话并设置 cookie
 */
export async function createSession(userId: string, roles: UserRole[], role: UserRole | null): Promise<void> {
  const expiresAt = new Date(Date.now() + SESSION_EXPIRY_MS);
  const session = await encrypt({ userId, role, roles, expiresAt });
  const cookieStore = await cookies();

  cookieStore.set(SESSION_COOKIE_NAME, session, {
    httpOnly: true,
    secure: isCookieSecure(),
    expires: expiresAt,
    sameSite: "lax",
    path: "/",
  });
}

/**
 * 激活当前会话中的一个角色
 */
export async function activateSessionRole(role: UserRole): Promise<SessionPayload | null> {
  const current = await getSession();

  if (!current || !current.roles.includes(role)) {
    return null;
  }

  await createSession(current.userId, current.roles, role);
  return {
    ...current,
    role,
  };
}

/**
 * 更新会话过期时间
 */
export async function updateSession(): Promise<SessionPayload | null> {
  const cookieStore = await cookies();
  const session = cookieStore.get(SESSION_COOKIE_NAME)?.value;
  const payload = await decrypt(session);

  if (!session || !payload) {
    return null;
  }

  const expires = new Date(Date.now() + SESSION_EXPIRY_MS);

  cookieStore.set(SESSION_COOKIE_NAME, session, {
    httpOnly: true,
    secure: isCookieSecure(),
    expires: expires,
    sameSite: "lax",
    path: "/",
  });

  return payload;
}

/**
 * 删除会话（登出）
 */
export async function deleteSession(): Promise<void> {
  const cookieStore = await cookies();
  cookieStore.delete(SESSION_COOKIE_NAME);
}

/**
 * 获取当前会话
 */
export async function getSession(): Promise<SessionPayload | null> {
  const cookieStore = await cookies();
  const session = cookieStore.get(SESSION_COOKIE_NAME)?.value;
  return decrypt(session);
}
