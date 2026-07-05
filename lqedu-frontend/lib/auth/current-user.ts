import "server-only";

import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import type { AuthenticatedIdentity } from "@/lib/auth/identity";

export class UserNotFoundError extends Error {
  constructor(public userId: string) {
    super("用户不存在");
    this.name = "UserNotFoundError";
  }
}

export async function getCurrentIdentity(): Promise<AuthenticatedIdentity | null> {
  const session = await getSession();
  if (!session) {
    return null;
  }
  try {
    return await backendAdminJson<AuthenticatedIdentity>(`/api/admin/iam/users/${session.userId}`);
  } catch (error) {
    if (error instanceof Error && error.message === "用户不存在") {
      throw new UserNotFoundError(session.userId);
    }
    console.warn("Current identity fetch failed", error);
    return null;
  }
}
