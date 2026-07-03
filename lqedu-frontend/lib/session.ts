import "server-only";
import { SignJWT, jwtVerify } from "jose";
import { cookies } from "next/headers";
import type { SessionPayload, UserRole } from "@/shared/types/auth";

// 从环境变量获取密钥，如果没有则使用默认值（仅用于开发）
const secretKey = process.env.SESSION_SECRET || "lqedu-dev-secret-key-change-in-production";
const encodedKey = new TextEncoder().encode(secretKey);

// 会话过期时间：7天
const SESSION_EXPIRY = 7 * 24 * 60 * 60 * 1000;

/**
 * 加密会话载荷为 JWT
 */
export async function encrypt(payload: SessionPayload): Promise<string> {
  return new SignJWT(payload as unknown as Record<string, unknown>)
    .setProtectedHeader({ alg: "HS256" })
    .setIssuedAt()
    .setExpirationTime("7d")
    .sign(encodedKey);
}

/**
 * 解密 JWT 并返回会话载荷
 */
export async function decrypt(session: string | undefined = ""): Promise<SessionPayload | null> {
  if (!session) return null;

  try {
    const { payload } = await jwtVerify(session, encodedKey, {
      algorithms: ["HS256"],
    });
    return payload as unknown as SessionPayload;
  } catch (error) {
    console.log("Failed to verify session:", error);
    return null;
  }
}

/**
 * 创建会话并设置 cookie
 */
export async function createSession(userId: string, roles: UserRole[], role: UserRole | null): Promise<void> {
  const expiresAt = new Date(Date.now() + SESSION_EXPIRY);
  const session = await encrypt({ userId, role, roles, expiresAt });
  const cookieStore = await cookies();

  cookieStore.set("session", session, {
    httpOnly: true,
    secure: process.env.NODE_ENV === "production",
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
  const session = cookieStore.get("session")?.value;
  const payload = await decrypt(session);

  if (!session || !payload) {
    return null;
  }

  const expires = new Date(Date.now() + SESSION_EXPIRY);

  cookieStore.set("session", session, {
    httpOnly: true,
    secure: process.env.NODE_ENV === "production",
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
  cookieStore.delete("session");
}

/**
 * 获取当前会话
 */
export async function getSession(): Promise<SessionPayload | null> {
  const cookieStore = await cookies();
  const session = cookieStore.get("session")?.value;
  return decrypt(session);
}
