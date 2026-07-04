import "server-only";

import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import type { AuthenticatedIdentity } from "@/lib/auth/identity";

export async function getCurrentIdentity(): Promise<AuthenticatedIdentity | null> {
  const session = await getSession();
  if (!session) {
    return null;
  }
  try {
    return await backendAdminJson<AuthenticatedIdentity>(`/api/admin/iam/users/${session.userId}`);
  } catch (error) {
    console.error("Current identity fetch failed", error);
    return null;
  }
}
