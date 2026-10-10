import "server-only";
import { cookies } from "next/headers";
import {
  SESSION_COOKIE_NAME,
  SESSION_EXPIRY_MS,
  signSessionToken,
  verifySessionToken,
} from "@/lib/auth/session-token";
import type { AuthTokens, SessionPayload, UserRole } from "@/shared/types/auth";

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

/** 会话 cookie 的唯一写入点（创建与令牌续期写回共用，避免 cookie 选项两处漂移）。 */
async function writeSession(payload: SessionPayload, expiresAt: Date): Promise<void> {
  const session = await encrypt(payload);
  const cookieStore = await cookies();

  cookieStore.set(SESSION_COOKIE_NAME, session, {
    httpOnly: true,
    secure: process.env.NODE_ENV === "production",
    expires: expiresAt,
    sameSite: "lax",
    path: "/",
  });
}

/**
 * 创建会话并设置 cookie。
 *
 * @param auth 后端令牌对（P0-2 子束 1）。legacy 模式或后端未签发令牌时传空 ——
 *   claim 里不含该字段，会话 JWT 与改造前逐字一致（本批「默认零行为变化」口径）。
 */
export async function createSession(
  userId: string,
  roles: UserRole[],
  role: UserRole | null,
  auth?: AuthTokens | null,
): Promise<void> {
  const expiresAt = new Date(Date.now() + SESSION_EXPIRY_MS);
  await writeSession({ userId, role, roles, expiresAt, ...(auth ? { auth } : {}) }, expiresAt);
}

/**
 * 激活当前会话中的一个角色
 */
export async function activateSessionRole(role: UserRole): Promise<SessionPayload | null> {
  const current = await getSession();

  if (!current || !current.roles.includes(role)) {
    return null;
  }

  // 原样保留令牌对：换角色只是切换 claim 里的激活角色，不是重新登录 ——
  // 丢掉令牌会让角色选择页的第二次请求在 dual / bearer 下退化成 Basic 或直接 401。
  await createSession(current.userId, current.roles, role, current.auth);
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
    secure: process.env.NODE_ENV === "production",
    expires: expires,
    sameSite: "lax",
    path: "/",
  });

  return payload;
}

/**
 * 把透明续期后的令牌对写回会话 cookie（P0-2 子束 1）。
 *
 * <p>保留 `userId` / 角色 / <b>原到期时间</b> —— 续期只更换凭据，不延长会话寿命；
 * 会话寿命由 refresh 令牌 TTL（与 {@link SESSION_EXPIRY_MS} 对齐）决定，
 * refresh 到期后即使 access 还在也会在下次续期失败时按 fail-closed 回登录。
 *
 * <p>返回 `false` 表示写回未成功：RSC 渲染期不允许写 cookie（Next 限制），或会话刚好
 * 失效。此时调用方仍可用手里的新令牌完成本次请求，只是 cookie 还是旧令牌 ——
 * 下一次请求会再续期一次（refresh 本版不轮换，重复续期无副作用）。
 */
export async function persistSessionAuthTokens(auth: AuthTokens): Promise<boolean> {
  const current = await getSession();
  if (!current) {
    return false;
  }

  try {
    await writeSession({ ...current, auth }, current.expiresAt);
    return true;
  } catch (error) {
    console.warn("Persist refreshed auth tokens failed", error);
    return false;
  }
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
